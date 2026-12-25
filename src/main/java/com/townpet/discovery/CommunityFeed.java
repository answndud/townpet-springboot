package com.townpet.discovery;

import com.townpet.relationship.api.BlockDirectory;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import org.jooq.Condition;
import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.Record;
import org.jooq.Table;
import org.jooq.impl.DSL;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
class CommunityFeed {
  private static final long COMMUNITY_POPULAR_MIN_RECOMMENDATIONS = 10L;
  private static final Table<?> COMMUNITY_ITEMS =
      DSL.table(DSL.name("townpet_community_feed_item")).as("c");
  // Popular lists hold publications only, so they join the table instead of the feed views. The
  // planner cannot push a join on the id into the views' UNION ALL and reads every publication.
  private static final Table<?> PUBLICATION = DSL.table(DSL.name("publication")).as("p");
  private static final Field<UUID> POST_ID = DSL.field(DSL.name("p", "id"), UUID.class);
  private static final Field<String> POST_TYPE = DSL.field(DSL.name("p", "type"), String.class);
  private static final Field<String> POST_TITLE = DSL.field(DSL.name("p", "title"), String.class);
  private static final Field<String> POST_BODY = DSL.field(DSL.name("p", "body"), String.class);
  private static final Field<UUID> POST_AUTHOR_ID =
      DSL.field(DSL.name("p", "author_member_id"), UUID.class);
  private static final Field<String> POST_ANIMAL_INTEREST_CODE =
      DSL.field(DSL.name("p", "animal_interest_code"), String.class);
  private static final Field<String> POST_LIFECYCLE =
      DSL.field(DSL.name("p", "lifecycle"), String.class);
  private static final Field<OffsetDateTime> POST_CREATED_AT =
      DSL.field(DSL.name("p", "created_at"), OffsetDateTime.class);
  private static final Field<OffsetDateTime> POST_UPDATED_AT =
      DSL.field(DSL.name("p", "updated_at"), OffsetDateTime.class);
  private static final Table<?> ANIMAL_TAG =
      DSL.table(DSL.name("content_animal_community")).as("a");
  private static final Field<String> TAG_KIND =
      DSL.field(DSL.name("a", "content_kind"), String.class);
  private static final Field<UUID> TAG_CONTENT_ID =
      DSL.field(DSL.name("a", "content_id"), UUID.class);
  private static final Field<String> TAG_ANIMAL_CODE =
      DSL.field(DSL.name("a", "animal_code"), String.class);
  private static final Table<?> LIKE_COUNTS = DSL.table(DSL.name("engagement_like_count")).as("l");
  private static final Field<UUID> COMMUNITY_SOURCE_ID =
      DSL.field(DSL.name("c", "source_id"), UUID.class);
  private static final Field<String> COMMUNITY_ITEM_KIND =
      DSL.field(DSL.name("c", "item_kind"), String.class);
  private static final Field<String> COMMUNITY_ITEM_TYPE =
      DSL.field(DSL.name("c", "item_type"), String.class);
  private static final Field<String> COMMUNITY_TITLE =
      DSL.field(DSL.name("c", "title"), String.class);
  private static final Field<String> COMMUNITY_SUMMARY =
      DSL.field(DSL.name("c", "summary"), String.class);
  private static final Field<UUID> COMMUNITY_AUTHOR_ID =
      DSL.field(DSL.name("c", "author_member_id"), UUID.class);
  private static final Field<UUID> COMMUNITY_NEIGHBORHOOD_ID =
      DSL.field(DSL.name("c", "neighborhood_id"), UUID.class);
  private static final Field<String> COMMUNITY_ANIMAL_CODE =
      DSL.field(DSL.name("c", "animal_code"), String.class);
  private static final Field<String> COMMUNITY_STATUS =
      DSL.field(DSL.name("c", "status"), String.class);
  private static final Field<OffsetDateTime> COMMUNITY_CREATED_AT =
      DSL.field(DSL.name("c", "created_at"), OffsetDateTime.class);
  private static final Field<OffsetDateTime> COMMUNITY_UPDATED_AT =
      DSL.field(DSL.name("c", "updated_at"), OffsetDateTime.class);
  private static final Field<String> COMMUNITY_TARGET_PATH =
      DSL.field(DSL.name("c", "target_path"), String.class);
  private static final Field<UUID> LIKE_COUNT_PUBLICATION_ID =
      DSL.field(DSL.name("l", "publication_id"), UUID.class);
  private static final Field<OffsetDateTime> LIKE_COUNT_CREATED_AT =
      DSL.field(DSL.name("l", "publication_created_at"), OffsetDateTime.class);
  private static final Field<Long> LIKE_COUNT = DSL.field(DSL.name("l", "like_count"), Long.class);
  // Inlined so that the planner can match the partial index on this threshold.
  private static final Condition IS_COMMUNITY_POPULAR =
      LIKE_COUNT.ge(DSL.inline(COMMUNITY_POPULAR_MIN_RECOMMENDATIONS));

  private final DSLContext query;
  private final BlockDirectory blocks;

  CommunityFeed(DSLContext query, BlockDirectory blocks) {
    this.query = query;
    this.blocks = blocks;
  }

  @Transactional(readOnly = true)
  Page list(
      @Nullable UUID viewerMemberId,
      boolean includeViewerNeighborhood,
      @Nullable String encodedCursor,
      int limit,
      @Nullable String searchQuery,
      @Nullable Instant from,
      @Nullable Instant to,
      @Nullable Set<String> animalInterestCodes,
      @Nullable Set<String> itemTypes) {
    return list(
        viewerMemberId,
        includeViewerNeighborhood,
        encodedCursor,
        limit,
        searchQuery,
        "ALL",
        from,
        to,
        animalInterestCodes,
        itemTypes);
  }

  Page list(
      @Nullable UUID viewerMemberId,
      boolean includeViewerNeighborhood,
      @Nullable String encodedCursor,
      int limit,
      @Nullable String searchQuery,
      String searchField,
      @Nullable Instant from,
      @Nullable Instant to,
      @Nullable Set<String> animalInterestCodes,
      @Nullable Set<String> itemTypes) {
    if (limit < 1 || limit > 50) throw new IllegalArgumentException("Invalid feed limit");
    if (from != null && to != null && !to.isAfter(from)) {
      throw new IllegalArgumentException("Invalid feed date range");
    }
    if (searchQuery != null && searchQuery.length() > 80) {
      throw new IllegalArgumentException("Invalid feed query");
    }
    validateSearchField(searchField);

    Cursor cursor = encodedCursor == null ? null : Cursor.decode(encodedCursor);
    Set<UUID> blockedAuthorIds = Set.of();
    if (viewerMemberId != null && includeViewerNeighborhood) {
      blockedAuthorIds = blocks.blockedAuthorIds(viewerMemberId);
    }

    List<Item> fetched =
        CommunityFeedQuery.build(
                query,
                new CommunityFeedQuery.Params(
                    from,
                    to,
                    searchQuery,
                    searchField,
                    animalInterestCodes,
                    itemTypes,
                    blockedAuthorIds,
                    cursor == null
                        ? null
                        : new CommunityFeedQuery.Cursor(
                            cursor.createdAt(), cursor.itemKind(), cursor.sourceId()),
                    limit))
            .fetch(CommunityFeed::toItem);

    boolean hasNext = fetched.size() > limit;
    List<Item> items = hasNext ? List.copyOf(fetched.subList(0, limit)) : List.copyOf(fetched);
    String nextCursor =
        hasNext
            ? Cursor.encode(
                items.getLast().createdAt(), items.getLast().itemKind(), items.getLast().sourceId())
            : null;
    return new Page(items, nextCursor, hasNext);
  }

  private static void validateSearchField(String searchField) {
    if (!searchField.equalsIgnoreCase("ALL")
        && !searchField.equalsIgnoreCase("TITLE")
        && !searchField.equalsIgnoreCase("BODY")) {
      throw new IllegalArgumentException("Invalid feed search field");
    }
  }

  private static Condition searchCondition(
      Field<String> title, Field<String> body, String term, String searchField) {
    if (searchField.equalsIgnoreCase("TITLE")) return title.likeIgnoreCase(term);
    if (searchField.equalsIgnoreCase("BODY")) return body.likeIgnoreCase(term);
    return title.likeIgnoreCase(term).or(body.likeIgnoreCase(term));
  }

  @Transactional(readOnly = true)
  Page listCommunity(
      @Nullable UUID viewerMemberId,
      boolean includeViewerNeighborhood,
      String animalCode,
      @Nullable Set<String> boardTypes,
      @Nullable String encodedCursor,
      int limit,
      @Nullable String searchQuery,
      String searchField,
      @Nullable Instant from,
      @Nullable Instant to) {
    if (limit < 1 || limit > 50) throw new IllegalArgumentException("Invalid feed limit");
    if (animalCode == null || animalCode.isBlank()) {
      throw new IllegalArgumentException("Animal community is required");
    }
    if (from != null && to != null && !to.isAfter(from)) {
      throw new IllegalArgumentException("Invalid feed date range");
    }
    if (searchQuery != null && searchQuery.length() > 80) {
      throw new IllegalArgumentException("Invalid feed query");
    }
    validateSearchField(searchField);

    Cursor cursor = encodedCursor == null ? null : Cursor.decode(encodedCursor);
    Condition condition = COMMUNITY_ANIMAL_CODE.eq(animalCode);
    if (boardTypes != null) {
      condition =
          boardTypes.isEmpty()
              ? condition.and(DSL.falseCondition())
              : condition.and(COMMUNITY_ITEM_TYPE.in(boardTypes));
    }
    if (from != null)
      condition = condition.and(COMMUNITY_CREATED_AT.ge(from.atOffset(ZoneOffset.UTC)));
    if (to != null) condition = condition.and(COMMUNITY_CREATED_AT.lt(to.atOffset(ZoneOffset.UTC)));
    if (searchQuery != null && !searchQuery.isBlank()) {
      String term = "%" + searchQuery.trim().toLowerCase(Locale.ROOT) + "%";
      condition =
          condition.and(searchCondition(COMMUNITY_TITLE, COMMUNITY_SUMMARY, term, searchField));
    }
    if (viewerMemberId != null && includeViewerNeighborhood) {
      Set<UUID> blockedAuthorIds = blocks.blockedAuthorIds(viewerMemberId);
      if (!blockedAuthorIds.isEmpty()) {
        condition =
            condition.and(
                COMMUNITY_AUTHOR_ID.isNull().or(COMMUNITY_AUTHOR_ID.notIn(blockedAuthorIds)));
      }
    }
    if (cursor != null) {
      OffsetDateTime cursorTime = cursor.createdAt().atOffset(ZoneOffset.UTC);
      condition =
          condition.and(
              COMMUNITY_CREATED_AT
                  .lt(cursorTime)
                  .or(
                      COMMUNITY_CREATED_AT
                          .eq(cursorTime)
                          .and(
                              COMMUNITY_ITEM_KIND
                                  .gt(cursor.itemKind())
                                  .or(
                                      COMMUNITY_ITEM_KIND
                                          .eq(cursor.itemKind())
                                          .and(COMMUNITY_SOURCE_ID.lt(cursor.sourceId()))))));
    }

    List<Item> fetched =
        query
            .select(
                COMMUNITY_SOURCE_ID,
                COMMUNITY_ITEM_KIND,
                COMMUNITY_ITEM_TYPE,
                COMMUNITY_TITLE,
                COMMUNITY_SUMMARY,
                COMMUNITY_AUTHOR_ID,
                COMMUNITY_NEIGHBORHOOD_ID,
                COMMUNITY_ANIMAL_CODE,
                COMMUNITY_STATUS,
                COMMUNITY_CREATED_AT,
                COMMUNITY_UPDATED_AT,
                COMMUNITY_TARGET_PATH)
            .from(COMMUNITY_ITEMS)
            .where(condition)
            .orderBy(
                COMMUNITY_CREATED_AT.desc(), COMMUNITY_ITEM_KIND.asc(), COMMUNITY_SOURCE_ID.desc())
            .limit(limit + 1)
            .fetch(
                record ->
                    new Item(
                        record.get(COMMUNITY_SOURCE_ID),
                        record.get(COMMUNITY_ITEM_KIND),
                        record.get(COMMUNITY_ITEM_TYPE),
                        record.get(COMMUNITY_TITLE),
                        record.get(COMMUNITY_SUMMARY),
                        record.get(COMMUNITY_AUTHOR_ID),
                        record.get(COMMUNITY_NEIGHBORHOOD_ID),
                        record.get(COMMUNITY_ANIMAL_CODE),
                        record.get(COMMUNITY_STATUS),
                        record.get(COMMUNITY_CREATED_AT).toInstant(),
                        record.get(COMMUNITY_UPDATED_AT).toInstant(),
                        record.get(COMMUNITY_TARGET_PATH),
                        null));

    boolean hasNext = fetched.size() > limit;
    List<Item> items = hasNext ? List.copyOf(fetched.subList(0, limit)) : List.copyOf(fetched);
    String nextCursor =
        hasNext
            ? Cursor.encode(
                items.getLast().createdAt(), items.getLast().itemKind(), items.getLast().sourceId())
            : null;
    return new Page(items, nextCursor, hasNext);
  }

  @Transactional(readOnly = true)
  Page listPopular(
      @Nullable UUID viewerMemberId,
      boolean includeViewerNeighborhood,
      @Nullable String encodedCursor,
      int limit,
      @Nullable String searchQuery,
      String searchField,
      @Nullable Instant from,
      @Nullable Instant to,
      @Nullable Set<String> itemTypes) {
    return popular(
        LIKE_COUNTS.join(PUBLICATION).on(POST_ID.eq(LIKE_COUNT_PUBLICATION_ID)),
        POST_ANIMAL_INTEREST_CODE,
        viewerMemberId,
        includeViewerNeighborhood,
        itemTypes,
        encodedCursor,
        limit,
        searchQuery,
        searchField,
        from,
        to);
  }

  @Transactional(readOnly = true)
  Page listPopularCommunity(
      @Nullable UUID viewerMemberId,
      boolean includeViewerNeighborhood,
      String animalCode,
      @Nullable Set<String> boardTypes,
      @Nullable String encodedCursor,
      int limit,
      @Nullable String searchQuery,
      String searchField,
      @Nullable Instant from,
      @Nullable Instant to) {
    if (animalCode == null || animalCode.isBlank()) {
      throw new IllegalArgumentException("Animal community is required");
    }
    return popular(
        LIKE_COUNTS
            .join(PUBLICATION)
            .on(POST_ID.eq(LIKE_COUNT_PUBLICATION_ID))
            .join(ANIMAL_TAG)
            .on(
                TAG_KIND
                    .eq(DSL.inline("PUBLICATION"))
                    .and(TAG_CONTENT_ID.eq(LIKE_COUNT_PUBLICATION_ID))
                    .and(TAG_ANIMAL_CODE.eq(animalCode))),
        TAG_ANIMAL_CODE,
        viewerMemberId,
        includeViewerNeighborhood,
        boardTypes,
        encodedCursor,
        limit,
        searchQuery,
        searchField,
        from,
        to);
  }

  private Page popular(
      Table<?> source,
      Field<String> animalCode,
      @Nullable UUID viewerMemberId,
      boolean includeViewerNeighborhood,
      @Nullable Set<String> publicationTypes,
      @Nullable String encodedCursor,
      int limit,
      @Nullable String searchQuery,
      String searchField,
      @Nullable Instant from,
      @Nullable Instant to) {
    validatePopularRequest(limit, searchQuery, searchField);
    validateDateRange(from, to);
    PopularCursor cursor = encodedCursor == null ? null : PopularCursor.decode(encodedCursor);
    Condition condition = POST_LIFECYCLE.eq("ACTIVE").and(IS_COMMUNITY_POPULAR);
    if (from != null)
      condition = condition.and(LIKE_COUNT_CREATED_AT.ge(from.atOffset(ZoneOffset.UTC)));
    if (to != null)
      condition = condition.and(LIKE_COUNT_CREATED_AT.lt(to.atOffset(ZoneOffset.UTC)));
    if (publicationTypes != null) {
      condition =
          publicationTypes.isEmpty()
              ? condition.and(DSL.falseCondition())
              : condition.and(POST_TYPE.in(publicationTypes));
    }
    if (searchQuery != null && !searchQuery.isBlank()) {
      String term = "%" + searchQuery.trim().toLowerCase(Locale.ROOT) + "%";
      condition = condition.and(searchCondition(POST_TITLE, POST_BODY, term, searchField));
    }
    if (viewerMemberId != null && includeViewerNeighborhood) {
      Set<UUID> blockedAuthorIds = blocks.blockedAuthorIds(viewerMemberId);
      if (!blockedAuthorIds.isEmpty()) {
        condition =
            condition.and(POST_AUTHOR_ID.isNull().or(POST_AUTHOR_ID.notIn(blockedAuthorIds)));
      }
    }
    if (cursor != null) {
      condition =
          condition.and(
              DSL.row(LIKE_COUNT_CREATED_AT, LIKE_COUNT_PUBLICATION_ID)
                  .lt(cursor.createdAt().atOffset(ZoneOffset.UTC), cursor.sourceId()));
    }
    List<Item> fetched =
        query
            .select(
                POST_ID,
                POST_TYPE,
                POST_TITLE,
                POST_BODY,
                POST_AUTHOR_ID,
                animalCode,
                POST_LIFECYCLE,
                POST_CREATED_AT,
                POST_UPDATED_AT,
                LIKE_COUNT)
            .from(source)
            .where(condition)
            .orderBy(LIKE_COUNT_CREATED_AT.desc(), LIKE_COUNT_PUBLICATION_ID.desc())
            .limit(limit + 1)
            .fetch(
                record ->
                    new Item(
                        record.get(POST_ID),
                        "PUBLICATION",
                        record.get(POST_TYPE),
                        record.get(POST_TITLE),
                        record.get(POST_BODY),
                        record.get(POST_AUTHOR_ID),
                        null,
                        record.get(animalCode),
                        record.get(POST_LIFECYCLE),
                        record.get(POST_CREATED_AT).toInstant(),
                        record.get(POST_UPDATED_AT).toInstant(),
                        "/posts/" + record.get(POST_ID),
                        record.get(LIKE_COUNT)));
    return popularPage(fetched, limit);
  }

  private static void validatePopularRequest(
      int limit, @Nullable String searchQuery, String searchField) {
    if (limit < 1 || limit > 50) throw new IllegalArgumentException("Invalid feed limit");
    if (searchQuery != null && searchQuery.length() > 80) {
      throw new IllegalArgumentException("Invalid feed query");
    }
    validateSearchField(searchField);
  }

  private static void validateDateRange(@Nullable Instant from, @Nullable Instant to) {
    if (from != null && to != null && !to.isAfter(from)) {
      throw new IllegalArgumentException("Invalid feed date range");
    }
  }

  private static Page popularPage(List<Item> fetched, int limit) {
    boolean hasNext = fetched.size() > limit;
    List<Item> items = hasNext ? List.copyOf(fetched.subList(0, limit)) : List.copyOf(fetched);
    String nextCursor =
        hasNext
            ? PopularCursor.encode(items.getLast().createdAt(), items.getLast().sourceId())
            : null;
    return new Page(items, nextCursor, hasNext);
  }

  private static Item toItem(Record record) {
    return new Item(
        record.get(CommunityFeedQuery.SOURCE_ID),
        record.get(CommunityFeedQuery.ITEM_KIND),
        record.get(CommunityFeedQuery.ITEM_TYPE),
        record.get(CommunityFeedQuery.TITLE),
        record.get(CommunityFeedQuery.SUMMARY),
        record.get(CommunityFeedQuery.AUTHOR_ID),
        record.get(CommunityFeedQuery.NEIGHBORHOOD_ID),
        record.get(CommunityFeedQuery.ANIMAL_INTEREST_CODE),
        record.get(CommunityFeedQuery.STATUS),
        record.get(CommunityFeedQuery.CREATED_AT).toInstant(),
        record.get(CommunityFeedQuery.UPDATED_AT).toInstant(),
        record.get(CommunityFeedQuery.TARGET_PATH),
        null);
  }

  record Page(List<Item> items, @Nullable String nextCursor, boolean hasNext) {}

  record Item(
      UUID sourceId,
      String itemKind,
      String itemType,
      String title,
      String summary,
      @Nullable UUID authorId,
      @Nullable UUID neighborhoodId,
      @Nullable String animalInterestCode,
      String status,
      Instant createdAt,
      Instant updatedAt,
      String targetPath,
      @Nullable Long recommendationCount) {}

  private record Cursor(Instant createdAt, String itemKind, UUID sourceId) {
    static String encode(Instant createdAt, String itemKind, UUID sourceId) {
      String value = createdAt + "|" + itemKind + "|" + sourceId;
      return Base64.getUrlEncoder()
          .withoutPadding()
          .encodeToString(value.getBytes(StandardCharsets.UTF_8));
    }

    static Cursor decode(String encoded) {
      try {
        String value = new String(Base64.getUrlDecoder().decode(encoded), StandardCharsets.UTF_8);
        String[] parts = value.split("\\|", -1);
        if (parts.length == 2) {
          return new Cursor(Instant.parse(parts[0]), "PUBLICATION", UUID.fromString(parts[1]));
        }
        if (parts.length != 3 || parts[1].isBlank()) {
          throw new IllegalArgumentException("Invalid feed cursor");
        }
        return new Cursor(Instant.parse(parts[0]), parts[1], UUID.fromString(parts[2]));
      } catch (IllegalArgumentException | DateTimeParseException exception) {
        throw new IllegalArgumentException("Invalid feed cursor", exception);
      }
    }
  }

  private record PopularCursor(Instant createdAt, UUID sourceId) {
    static String encode(Instant createdAt, UUID sourceId) {
      String value = "v1|" + createdAt + "|" + sourceId;
      return Base64.getUrlEncoder()
          .withoutPadding()
          .encodeToString(value.getBytes(StandardCharsets.UTF_8));
    }

    static PopularCursor decode(String encoded) {
      try {
        String value = new String(Base64.getUrlDecoder().decode(encoded), StandardCharsets.UTF_8);
        String[] parts = value.split("\\|", -1);
        if (parts.length != 3 || !parts[0].equals("v1")) {
          throw new IllegalArgumentException("Invalid popular cursor");
        }
        return new PopularCursor(Instant.parse(parts[1]), UUID.fromString(parts[2]));
      } catch (IllegalArgumentException | DateTimeParseException exception) {
        throw new IllegalArgumentException("Invalid popular cursor", exception);
      }
    }
  }
}
