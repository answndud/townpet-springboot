package com.townpet.discovery;

import com.townpet.common.LikePattern;
import com.townpet.publication.api.PublicationFeed;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.jooq.Condition;
import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.Name;
import org.jooq.Record;
import org.jooq.Select;
import org.jooq.SelectSelectStep;
import org.jooq.Table;
import org.jooq.impl.DSL;
import org.springframework.lang.Nullable;

/**
 * Builds the public feed query shared by the HTTP path and performance diagnostics.
 *
 * <p>Reading the newest rows of the {@code townpet_public_feed_item} view makes PostgreSQL read
 * and sort every public row of every source, because it cannot use the per-table feed indexes
 * below the view's UNION ALL. This query asks each source for its own newest rows instead, which
 * each feed index answers directly, and merges those. The sources below must return exactly the
 * rows of the view; {@code CommunityFeedQueryEquivalenceIntegrationTest} compares them.
 */
final class CommunityFeedQuery {
  static final Field<UUID> SOURCE_ID = DSL.field(DSL.name("f", "source_id"), UUID.class);
  static final Field<String> ITEM_KIND = DSL.field(DSL.name("f", "item_kind"), String.class);
  static final Field<String> ITEM_TYPE = DSL.field(DSL.name("f", "item_type"), String.class);
  static final Field<String> TITLE = DSL.field(DSL.name("f", "title"), String.class);
  static final Field<String> SUMMARY = DSL.field(DSL.name("f", "summary"), String.class);
  static final Field<String> SUMMARY_EXCERPT =
      DSL.left(SUMMARY, DSL.inline(PublicationFeed.LIST_BODY_LENGTH)).as("summary");
  static final Field<UUID> AUTHOR_ID = DSL.field(DSL.name("f", "author_member_id"), UUID.class);
  static final Field<UUID> NEIGHBORHOOD_ID =
      DSL.field(DSL.name("f", "neighborhood_id"), UUID.class);
  static final Field<String> ANIMAL_INTEREST_CODE =
      DSL.field(DSL.name("f", "animal_interest_code"), String.class);
  static final Field<String> STATUS = DSL.field(DSL.name("f", "status"), String.class);
  static final Field<OffsetDateTime> CREATED_AT =
      DSL.field(DSL.name("f", "created_at"), OffsetDateTime.class);
  static final Field<OffsetDateTime> UPDATED_AT =
      DSL.field(DSL.name("f", "updated_at"), OffsetDateTime.class);
  static final Field<String> TARGET_PATH = DSL.field(DSL.name("f", "target_path"), String.class);

  private static final Name BLOCKED = DSL.name("blocked_author");
  private static final Field<UUID> BLOCKED_ID =
      DSL.field(DSL.name("blocked_author", "id"), UUID.class);
  private static final List<Field<?>> FIELDS =
      List.of(
          SOURCE_ID,
          ITEM_KIND,
          ITEM_TYPE,
          TITLE,
          SUMMARY,
          AUTHOR_ID,
          NEIGHBORHOOD_ID,
          ANIMAL_INTEREST_CODE,
          STATUS,
          CREATED_AT,
          UPDATED_AT,
          TARGET_PATH);
  // Only the merged page is shortened, so searches inside a source still see the whole text.
  private static final List<Field<?>> RESULT_FIELDS =
      FIELDS.stream().<Field<?>>map(field -> field == SUMMARY ? SUMMARY_EXCERPT : field).toList();

  private CommunityFeedQuery() {}

  static Select<?> build(DSLContext query, Params params) {
    Select<Record> candidates =
        Source.ALL.stream()
            .filter(source -> source.canContain(params.itemTypes()))
            .filter(source -> params.town() == null || source.townCondition() != null)
            .map(source -> newest(query, source, params))
            .reduce(Select::unionAll)
            .orElseThrow();
    return selectFields(query, params.blockedAuthorIds())
        .from(candidates.asTable("f"))
        .orderBy(CREATED_AT.desc(), ITEM_KIND.asc(), SOURCE_ID.desc())
        .limit(params.limit() + 1);
  }

  /** Sends a long block list once, as one array that every source checks as a hashed set. */
  private static SelectSelectStep<Record> selectFields(
      DSLContext query, @Nullable Set<UUID> blockedAuthorIds) {
    if (blockedAuthorIds == null || blockedAuthorIds.isEmpty()) return query.select(RESULT_FIELDS);
    Field<UUID> ids =
        DSL.field("unnest({0})", UUID.class, DSL.val(blockedAuthorIds.toArray(UUID[]::new)));
    return query.with(BLOCKED.fields("id").as(DSL.select(ids))).select(RESULT_FIELDS);
  }

  /** The newest matching rows of one source; {@code item_kind} is constant within a source. */
  private static Select<Record> newest(DSLContext query, Source source, Params params) {
    return query
        .select(FIELDS)
        .from(source.items(params.communityAnimalCode(), params.town()).as("f"))
        .where(condition(params))
        .orderBy(CREATED_AT.desc(), SOURCE_ID.desc())
        .limit(params.limit() + 1);
  }

  private static Condition condition(Params params) {
    Condition condition = DSL.trueCondition();
    if (params.from() != null) condition = condition.and(CREATED_AT.ge(utc(params.from())));
    if (params.to() != null) condition = condition.and(CREATED_AT.lt(utc(params.to())));
    if (params.searchQuery() != null && !params.searchQuery().isBlank()) {
      String term =
          LikePattern.containing(params.searchQuery().trim().toLowerCase(java.util.Locale.ROOT));
      condition = condition.and(searchCondition(term, params.searchField()));
    }
    if (params.itemTypes() != null) {
      condition =
          params.itemTypes().isEmpty()
              ? condition.and(DSL.falseCondition())
              : condition.and(ITEM_TYPE.in(params.itemTypes()));
    }
    if (params.animalInterestCodes() != null) {
      condition =
          params.animalInterestCodes().isEmpty()
              ? condition.and(ANIMAL_INTEREST_CODE.isNull())
              : condition.and(
                  ANIMAL_INTEREST_CODE
                      .isNull()
                      .or(ANIMAL_INTEREST_CODE.in(params.animalInterestCodes())));
    }
    if (params.blockedAuthorIds() != null && !params.blockedAuthorIds().isEmpty()) {
      condition =
          condition.and(
              AUTHOR_ID
                  .isNull()
                  .or(AUTHOR_ID.notIn(DSL.select(BLOCKED_ID).from(BLOCKED))));
    }
    if (params.followerId() != null) {
      condition =
          condition.and(
              "f.author_member_id IN (SELECT r.followed_member_id FROM relationship_follow r"
                  + " LEFT JOIN member_profile p ON p.member_id = r.followed_member_id"
                  + " WHERE r.follower_member_id = {0} AND coalesce(p.show_public_posts, true))",
              DSL.val(params.followerId()));
    }
    if (params.cursor() != null) {
      OffsetDateTime cursorTime = utc(params.cursor().createdAt());
      // The first comparison is implied by the second; it is the part an index can seek to.
      condition =
          condition
              .and(CREATED_AT.le(cursorTime))
              .and(
                  CREATED_AT
                      .lt(cursorTime)
                      .or(
                          CREATED_AT
                              .eq(cursorTime)
                              .and(
                                  ITEM_KIND
                                      .gt(params.cursor().itemKind())
                                      .or(
                                          ITEM_KIND
                                              .eq(params.cursor().itemKind())
                                              .and(SOURCE_ID.lt(params.cursor().sourceId()))))));
    }
    return condition;
  }

  private static Condition searchCondition(String term, String searchField) {
    if (searchField.equalsIgnoreCase("TITLE")) return TITLE.likeIgnoreCase(term);
    if (searchField.equalsIgnoreCase("BODY")) return SUMMARY.likeIgnoreCase(term);
    return TITLE.likeIgnoreCase(term).or(SUMMARY.likeIgnoreCase(term));
  }

  private static OffsetDateTime utc(Instant value) {
    return value.atOffset(ZoneOffset.UTC);
  }

  /**
   * @param communityAnimalCode restricts the feed to items tagged with this animal community, and
   *     reports that code instead of the item's own animal interest
   * @param followerId restricts the feed to authors this member follows, except those who hide
   *     their posts from their profile
   * @param town restricts the feed to items of this neighborhood
   */
  record Params(
      @Nullable String communityAnimalCode,
      @Nullable Instant from,
      @Nullable Instant to,
      @Nullable String searchQuery,
      String searchField,
      @Nullable Set<String> animalInterestCodes,
      @Nullable Set<String> itemTypes,
      @Nullable Set<UUID> blockedAuthorIds,
      @Nullable Cursor cursor,
      int limit,
      @Nullable UUID followerId,
      @Nullable Town town) {
    Params(
        @Nullable String communityAnimalCode,
        @Nullable Instant from,
        @Nullable Instant to,
        @Nullable String searchQuery,
        String searchField,
        @Nullable Set<String> animalInterestCodes,
        @Nullable Set<String> itemTypes,
        @Nullable Set<UUID> blockedAuthorIds,
        @Nullable Cursor cursor,
        int limit) {
      this(
          communityAnimalCode,
          from,
          to,
          searchQuery,
          searchField,
          animalInterestCodes,
          itemTypes,
          blockedAuthorIds,
          cursor,
          limit,
          null,
          null);
    }
  }

  /**
   * @param addressPattern what an address in the town starts with, for posts that name their place
   *     in words instead of choosing a neighborhood
   */
  record Town(UUID id, String addressPattern) {
    /** A name is a province and a district, such as "경남 고성군"; an address may spell the province out. */
    static Town of(UUID id, String name) {
      String[] parts = name.trim().split("\\s+", 2);
      String province =
          switch (parts[0]) {
            case "경남" -> "(경남|경상남)";
            case "경북" -> "(경북|경상북)";
            case "전북" -> "(전북|전라북)";
            case "전남광주" -> "(전남|전라남|광주)";
            case "충남" -> "(충남|충청남)";
            case "충북" -> "(충북|충청북)";
            default -> literal(parts[0]);
          };
      String district =
          parts.length < 2 ? "" : "\\s+" + literal(parts[1]).replaceAll("\\s+", "\\\\s+");
      return new Town(id, "^\\s*" + province + "\\S*" + district + "(\\s|,|$)");
    }

    private static String literal(String text) {
      return text.replaceAll("[^\\p{L}\\p{N}\\s]", "\\\\$0");
    }
  }

  record Cursor(Instant createdAt, String itemKind, UUID sourceId) {}

  /**
   * One table of the public feed, as the matching branch of {@code townpet_public_feed_item}.
   *
   * @param itemType the type of every item, or null when the table holds several types
   * @param townCondition picks the rows of a town, by its id {1} or its address pattern {2}; null
   *     when the rows belong to no place
   */
  private record Source(
      String itemKind,
      @Nullable String itemType,
      String typeColumn,
      String title,
      String summary,
      String authorId,
      String neighborhoodId,
      String animalInterestCode,
      String status,
      String createdAt,
      String updatedAt,
      String targetPath,
      String table,
      String publicCondition,
      @Nullable String townCondition) {
    private static final String IN_TOWN = "s.neighborhood_id = {1}";
    private static final String NO_ID = "NULL::uuid";
    private static final String NO_CODE = "NULL::varchar(40)";
    static final List<Source> ALL =
        List.of(
            new Source(
                "PUBLICATION",
                null,
                "s.type",
                "s.title",
                "s.body",
                "s.author_member_id",
                NO_ID,
                "s.animal_interest_code",
                "s.lifecycle",
                "s.created_at",
                "s.updated_at",
                "'/posts/' || s.id::text",
                "publication",
                "s.lifecycle = 'ACTIVE'",
                null),
            listing(
                "MARKETPLACE",
                "market_listing",
                "s.owner_member_id",
                "'/marketplace/' || s.id::text",
                "s.hidden_at IS NULL AND s.status IN ('AVAILABLE', 'RESERVED')",
                IN_TOWN),
            new Source(
                "ADOPTION",
                "ADOPTION",
                "'ADOPTION'::varchar(40)",
                "s.title",
                "s.description",
                "s.publisher_member_id",
                "s.neighborhood_id",
                "CASE WHEN UPPER(s.species) LIKE 'DOG%' THEN 'DOG' "
                    + "WHEN UPPER(s.species) LIKE 'CAT%' THEN 'CAT' ELSE 'OTHER' END::varchar(40)",
                "s.status",
                "s.created_at",
                "s.updated_at",
                "'/adoptions/' || s.id::text",
                "adoption_listing",
                "s.hidden_at IS NULL AND s.status IN ('OPEN', 'RESERVED')",
                IN_TOWN),
            listing(
                "LOST_FOUND",
                "lost_found_alert",
                "s.reporter_member_id",
                "'/lost-found/' || s.id::text",
                "s.hidden_at IS NULL AND s.status = 'ACTIVE'",
                IN_TOWN),
            new Source(
                "HOSPITAL_REVIEW",
                "HOSPITAL_REVIEW",
                "'HOSPITAL_REVIEW'::varchar(40)",
                "s.hospital_name",
                "s.body",
                "s.author_member_id",
                NO_ID,
                NO_CODE,
                "'ACTIVE'::varchar(40)",
                "s.created_at",
                "s.updated_at",
                "'/hospital-reviews/' || s.id::text",
                "hospital_review",
                "s.hidden_at IS NULL",
                "s.address ~ {2}"),
            new Source(
                "GATHERING",
                "GATHERING",
                "'GATHERING'::varchar(40)",
                "s.title",
                "s.description",
                "s.host_member_id",
                NO_ID,
                NO_CODE,
                "s.status",
                "s.created_at",
                "s.created_at",
                "'/gatherings/' || s.id::text",
                "gathering",
                "s.hidden_at IS NULL AND s.status = 'ACTIVE' AND s.starts_at > CURRENT_TIMESTAMP",
                IN_TOWN),
            listing(
                "CARE_REQUEST",
                "care_request",
                "s.requester_member_id",
                "'/care/' || s.id::text",
                "s.hidden_at IS NULL AND s.status = 'OPEN' AND s.starts_at > CURRENT_TIMESTAMP",
                IN_TOWN),
            listing(
                "VOLUNTEER",
                "volunteer_opportunity",
                "s.publisher_member_id",
                "'/volunteer/' || s.id::text",
                "s.hidden_at IS NULL AND s.status IN ('OPEN', 'FULL') AND s.starts_at > CURRENT_TIMESTAMP",
                "s.location ~ {2}"),
            new Source(
                "RESOURCE",
                null,
                "s.kind",
                "s.title",
                "s.summary",
                NO_ID,
                NO_ID,
                NO_CODE,
                "s.kind",
                "s.updated_at",
                "s.updated_at",
                "'/guides/' || s.id::text",
                "local_resource",
                "TRUE",
                null));
    private static final Set<String> SINGLE_TABLE_TYPES =
        ALL.stream()
            .map(Source::itemType)
            .filter(Objects::nonNull)
            .collect(Collectors.toUnmodifiableSet());

    private static Source listing(
        String kind, String table, String authorId, String targetPath, String publicCondition,
        @Nullable String townCondition) {
      return new Source(
          kind,
          kind,
          "'" + kind + "'::varchar(40)",
          "s.title",
          "s.description",
          authorId,
          NO_ID,
          NO_CODE,
          "s.status",
          "s.created_at",
          "s.updated_at",
          targetPath,
          table,
          publicCondition,
          townCondition);
    }

    /** False only when no row can have a requested type, which saves reading the whole table. */
    boolean canContain(@Nullable Set<String> itemTypes) {
      if (itemTypes == null) return true;
      return itemType != null
          ? itemTypes.contains(itemType)
          : !SINGLE_TABLE_TYPES.containsAll(itemTypes) || itemTypes.isEmpty();
    }

    Table<?> items(@Nullable String communityAnimalCode, @Nullable Town town) {
      boolean community = communityAnimalCode != null;
      String sql =
          "(SELECT s.id AS source_id"
              + column("'" + itemKind + "'::varchar(40)", "item_kind")
              + column(typeColumn, "item_type")
              + column(title, "title")
              + column(summary, "summary")
              + column(authorId, "author_member_id")
              + column(neighborhoodId, "neighborhood_id")
              + column(community ? "c.animal_code" : animalInterestCode, "animal_interest_code")
              + column(status, "status")
              + column(createdAt, "created_at")
              + column(updatedAt, "updated_at")
              + column(targetPath, "target_path")
              + " FROM "
              + table
              + " s"
              + (community
                  ? " JOIN content_animal_community c ON c.content_id = s.id AND c.content_kind = '"
                      + itemKind
                      + "' AND c.animal_code = {0}"
                  : "")
              + " WHERE "
              + publicCondition
              + (town == null ? "" : " AND " + townCondition)
              + ")";
      return DSL.table(
          sql,
          DSL.val(communityAnimalCode),
          DSL.val(town == null ? null : town.id()),
          DSL.val(town == null ? null : town.addressPattern()));
    }

    private static String column(String expression, String alias) {
      return ", " + expression + " AS " + alias;
    }
  }
}
