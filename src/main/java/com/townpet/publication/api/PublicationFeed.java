package com.townpet.publication.api;

import static org.jooq.impl.DSL.field;
import static org.jooq.impl.DSL.inline;
import static org.jooq.impl.DSL.left;
import static org.jooq.impl.DSL.name;
import static org.jooq.impl.DSL.noCondition;
import static org.jooq.impl.DSL.row;
import static org.jooq.impl.DSL.table;

import com.townpet.common.LikePattern;
import com.townpet.common.PageCursor;
import com.townpet.relationship.api.BlockDirectory;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import org.jooq.Condition;
import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.Record;
import org.jooq.Table;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class PublicationFeed {
  /** Lists carry only the start of a body; searches still match all of it. */
  public static final int LIST_BODY_LENGTH = 200;

  private static final Table<?> PUBLICATION = table(name("publication")).as("p");
  private static final Field<UUID> ID = field(name("p", "id"), UUID.class);
  private static final Field<UUID> AUTHOR_ID = field(name("p", "author_member_id"), UUID.class);
  private static final Field<String> TYPE = field(name("p", "type"), String.class);
  private static final Field<String> ANIMAL_INTEREST_CODE =
      field(name("p", "animal_interest_code"), String.class);
  private static final Field<String> TITLE = field(name("p", "title"), String.class);
  private static final Field<String> BODY = field(name("p", "body"), String.class);
  private static final Field<String> BODY_EXCERPT =
      left(BODY, inline(LIST_BODY_LENGTH)).as("body_excerpt");
  private static final Field<String> LIFECYCLE = field(name("p", "lifecycle"), String.class);
  private static final Field<OffsetDateTime> CREATED_AT =
      field(name("p", "created_at"), OffsetDateTime.class);
  private static final Field<OffsetDateTime> UPDATED_AT =
      field(name("p", "updated_at"), OffsetDateTime.class);
  private static final Field<Long> VERSION = field(name("p", "version"), Long.class);
  private static final Table<?> LIKE_COUNTS = table(name("engagement_like_count")).as("l");
  private static final Field<UUID> LIKE_COUNT_PUBLICATION_ID =
      field(name("l", "publication_id"), UUID.class);
  private static final Field<OffsetDateTime> LIKE_COUNT_CREATED_AT =
      field(name("l", "publication_created_at"), OffsetDateTime.class);
  private static final Field<Long> LIKE_COUNT = field(name("l", "like_count"), Long.class);

  private final DSLContext query;
  private final BlockDirectory blocks;
  private final PopularThresholds thresholds;

  PublicationFeed(DSLContext query, BlockDirectory blocks, PopularThresholds thresholds) {
    this.query = query;
    this.blocks = blocks;
    this.thresholds = thresholds;
  }

  @Transactional(readOnly = true)
  public Page list(
      @Nullable UUID viewerMemberId,
      boolean applyViewerPolicy,
      @Nullable String encodedCursor,
      int limit) {
    return list(viewerMemberId, applyViewerPolicy, encodedCursor, limit, null);
  }

  @Transactional(readOnly = true)
  public Page popular(int limit) {
    PopularPage page = popularPage(null, limit, null, null, "ALL");
    return new Page(
        page.items().stream().map(PopularItem::publication).toList(),
        page.nextCursor(),
        page.hasNext());
  }

  @Transactional(readOnly = true)
  public List<PopularItem> popularRanked(int limit) {
    return popularRanked(limit, null, "ALL");
  }

  @Transactional(readOnly = true)
  public List<PopularItem> popularRanked(
      int limit, @Nullable String searchQuery, String searchField) {
    return popularPage(null, limit, null, searchQuery, searchField).items();
  }

  @Transactional(readOnly = true)
  public PopularPage popularPage(
      @Nullable UUID viewerMemberId,
      int limit,
      @Nullable String encodedCursor,
      @Nullable String searchQuery,
      String searchField) {
    if (limit < 1 || limit > 50) throw new IllegalArgumentException("Invalid popular limit");
    if (searchQuery != null && searchQuery.length() > 80) {
      throw new IllegalArgumentException("Invalid feed query");
    }
    if (!searchField.equalsIgnoreCase("ALL")
        && !searchField.equalsIgnoreCase("TITLE")
        && !searchField.equalsIgnoreCase("BODY")) {
      throw new IllegalArgumentException("Invalid feed search field");
    }
    PageCursor cursor = encodedCursor == null ? null : PageCursor.decode(encodedCursor);
    // Inlined so that the planner can match a partial index of V071.
    Condition condition =
        popularCondition(searchQuery, searchField)
            .and(LIKE_COUNT.ge(inline(thresholds.of(PopularThresholds.ALL))));
    if (viewerMemberId != null) condition = condition.and(visibleTo(viewerMemberId));
    if (cursor != null) {
      condition =
          condition.and(
              row(LIKE_COUNT_CREATED_AT, LIKE_COUNT_PUBLICATION_ID)
                  .lt(cursor.createdAt().atOffset(ZoneOffset.UTC), cursor.id()));
    }
    List<PopularItem> fetched =
        query
            .select(
                ID,
                AUTHOR_ID,
                TYPE,
                ANIMAL_INTEREST_CODE,
                TITLE,
                BODY_EXCERPT,
                LIFECYCLE,
                CREATED_AT,
                UPDATED_AT,
                VERSION,
                LIKE_COUNT)
            .from(LIKE_COUNTS)
            .join(PUBLICATION)
            .on(ID.eq(LIKE_COUNT_PUBLICATION_ID))
            .where(condition)
            .orderBy(LIKE_COUNT_CREATED_AT.desc(), LIKE_COUNT_PUBLICATION_ID.desc())
            .limit(limit + 1)
            .fetch(
                record -> new PopularItem(toItem(record), valueOrZero(record.get(LIKE_COUNT))));
    boolean hasNext = fetched.size() > limit;
    List<PopularItem> items =
        hasNext ? List.copyOf(fetched.subList(0, limit)) : List.copyOf(fetched);
    String nextCursor =
        hasNext
            ? new PageCursor(
                    items.getLast().publication().createdAt(), items.getLast().publication().id())
                .encode()
            : null;
    return new PopularPage(items, nextCursor, hasNext);
  }

  /** Posts by guests have no author to block, so they stay visible. */
  private Condition visibleTo(UUID viewerMemberId) {
    Set<UUID> blockedAuthorIds = blocks.blockedMemberIds(viewerMemberId);
    return blockedAuthorIds.isEmpty()
        ? noCondition()
        : AUTHOR_ID.isNull().or(AUTHOR_ID.notIn(blockedAuthorIds));
  }

  private static Condition popularCondition(@Nullable String searchQuery, String searchField) {
    Condition condition = LIFECYCLE.eq("ACTIVE");
    if (searchQuery != null && !searchQuery.isBlank()) {
      String term = LikePattern.containing(searchQuery.trim().toLowerCase(Locale.ROOT));
      if (searchField.equalsIgnoreCase("TITLE"))
        condition = condition.and(TITLE.likeIgnoreCase(term));
      else if (searchField.equalsIgnoreCase("BODY"))
        condition = condition.and(BODY.likeIgnoreCase(term));
      else condition = condition.and(TITLE.likeIgnoreCase(term).or(BODY.likeIgnoreCase(term)));
    }
    return condition;
  }

  private static Item toItem(Record record) {
    return new Item(
        record.get(ID),
        record.get(TYPE),
        record.get(TITLE),
        record.get(BODY_EXCERPT),
        record.get(AUTHOR_ID),
        record.get(ANIMAL_INTEREST_CODE),
        record.get(LIFECYCLE),
        record.get(CREATED_AT).toInstant(),
        record.get(UPDATED_AT).toInstant(),
        record.get(VERSION));
  }

  private static long valueOrZero(@Nullable Long value) {
    return value == null ? 0L : value;
  }

  @Transactional(readOnly = true)
  public Page list(
      @Nullable UUID viewerMemberId,
      boolean applyViewerPolicy,
      @Nullable String encodedCursor,
      int limit,
      @Nullable String searchQuery) {
    return list(
        viewerMemberId,
        applyViewerPolicy,
        encodedCursor,
        limit,
        searchQuery,
        null,
        null,
        null,
        null);
  }

  public record PopularItem(Item publication, long recommendationCount) {}

  public record PopularPage(
      List<PopularItem> items, @Nullable String nextCursor, boolean hasNext) {}

  @Transactional(readOnly = true)
  public Page list(
      @Nullable UUID viewerMemberId,
      boolean applyViewerPolicy,
      @Nullable String encodedCursor,
      int limit,
      @Nullable String searchQuery,
      @Nullable Instant from,
      @Nullable Instant to) {
    return list(
        viewerMemberId, applyViewerPolicy, encodedCursor, limit, searchQuery, from, to, null, null);
  }

  @Transactional(readOnly = true)
  public Page list(
      @Nullable UUID viewerMemberId,
      boolean applyViewerPolicy,
      @Nullable String encodedCursor,
      int limit,
      @Nullable String searchQuery,
      @Nullable Instant from,
      @Nullable Instant to,
      @Nullable Set<String> animalInterestCodes,
      @Nullable String publicationType) {
    if (limit < 1 || limit > 50) throw new IllegalArgumentException("Invalid feed limit");
    if (from != null && to != null && !to.isAfter(from)) {
      throw new IllegalArgumentException("Invalid feed date range");
    }
    if (searchQuery != null && searchQuery.length() > 80) {
      throw new IllegalArgumentException("Invalid feed query");
    }
    PageCursor cursor = encodedCursor == null ? null : PageCursor.decode(encodedCursor);
    Condition condition = LIFECYCLE.eq("ACTIVE");
    if (from != null) condition = condition.and(CREATED_AT.ge(from.atOffset(ZoneOffset.UTC)));
    if (to != null) condition = condition.and(CREATED_AT.lt(to.atOffset(ZoneOffset.UTC)));
    if (searchQuery != null && !searchQuery.isBlank()) {
      String term = LikePattern.containing(searchQuery.trim().toLowerCase(Locale.ROOT));
      condition = condition.and(TITLE.likeIgnoreCase(term).or(BODY.likeIgnoreCase(term)));
    }
    if (publicationType != null && !publicationType.isBlank()) {
      condition = condition.and(TYPE.eq(publicationType));
    }
    if (animalInterestCodes != null) {
      condition =
          animalInterestCodes.isEmpty()
              ? condition.and(ANIMAL_INTEREST_CODE.isNull())
              : condition.and(
                  ANIMAL_INTEREST_CODE.isNull().or(ANIMAL_INTEREST_CODE.in(animalInterestCodes)));
    }
    if (viewerMemberId != null && applyViewerPolicy) {
      condition = condition.and(visibleTo(viewerMemberId));
    }
    if (cursor != null) {
      OffsetDateTime cursorTime = cursor.createdAt().atOffset(ZoneOffset.UTC);
      condition =
          condition.and(
              CREATED_AT.lt(cursorTime).or(CREATED_AT.eq(cursorTime).and(ID.lt(cursor.id()))));
    }

    List<Item> fetched =
        query
            .select(
                ID,
                AUTHOR_ID,
                TYPE,
                ANIMAL_INTEREST_CODE,
                TITLE,
                BODY_EXCERPT,
                LIFECYCLE,
                CREATED_AT,
                UPDATED_AT,
                VERSION)
            .from(PUBLICATION)
            .where(condition)
            .orderBy(CREATED_AT.desc(), ID.desc())
            .limit(limit + 1)
            .fetch(
                record ->
                    new Item(
                        record.get(ID),
                        record.get(TYPE),
                        record.get(TITLE),
                        record.get(BODY_EXCERPT),
                        record.get(AUTHOR_ID),
                        record.get(ANIMAL_INTEREST_CODE),
                        record.get(LIFECYCLE),
                        record.get(CREATED_AT).toInstant(),
                        record.get(UPDATED_AT).toInstant(),
                        record.get(VERSION)));

    boolean hasNext = fetched.size() > limit;
    List<Item> items = hasNext ? List.copyOf(fetched.subList(0, limit)) : List.copyOf(fetched);
    String nextCursor =
        hasNext
            ? new PageCursor(items.getLast().createdAt(), items.getLast().id()).encode()
            : null;
    return new Page(items, nextCursor, hasNext);
  }

  public record Page(
      List<Item> items, @Nullable String nextCursor, boolean hasNext) {}

  public record Item(
      UUID id,
      String type,
      String title,
      String body,
      UUID authorId,
      @Nullable String animalInterestCode,
      String lifecycle,
      Instant createdAt,
      Instant updatedAt,
      long version) {}
}
