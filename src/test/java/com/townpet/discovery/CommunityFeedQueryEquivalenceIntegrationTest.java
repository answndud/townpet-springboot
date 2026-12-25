package com.townpet.discovery;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.jooq.Condition;
import org.jooq.DSLContext;
import org.jooq.Record;
import org.jooq.SQLDialect;
import org.jooq.impl.DSL;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * Compares the per-source feed query with the same filters, order and cursor applied directly to
 * the public feed views, over rows of every source that share the same creation times.
 */
@Tag("integration")
class CommunityFeedQueryEquivalenceIntegrationTest {
  private static final Instant BASE = Instant.parse("2026-01-01T00:00:00Z");
  private static final int LIMIT = 7;
  private static final PostgreSQLContainer<?> POSTGRES =
      new PostgreSQLContainer<>(
              DockerImageName.parse("postgis/postgis:18-3.6").asCompatibleSubstituteFor("postgres"))
          .withDatabaseName("townpet")
          .withUsername("townpet_app")
          .withPassword("townpet_test");
  private static Connection connection;
  private static DSLContext query;

  @BeforeAll
  static void setUp() throws SQLException {
    POSTGRES.start();
    connection =
        DriverManager.getConnection(
            POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
    query = DSL.using(connection, SQLDialect.POSTGRES);
    try (Statement statement = connection.createStatement()) {
      statement.execute("CREATE EXTENSION IF NOT EXISTS postgis");
      statement.execute("CREATE EXTENSION IF NOT EXISTS citext");
    }
    Flyway.configure()
        .dataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())
        .locations("classpath:db/migration")
        .cleanDisabled(true)
        .load()
        .migrate();
    seed();
  }

  @AfterAll
  static void tearDown() throws SQLException {
    if (connection != null) connection.close();
    POSTGRES.stop();
  }

  @Test
  void unfilteredFeedReturnsEveryRowAndColumnOfTheView() {
    List<Record> rows = assertSamePages(Filter.NONE);

    assertThat(rows).hasSize(query.fetchCount(DSL.table("townpet_public_feed_item")));
    assertThat(rows)
        .extracting(row -> row.get(CommunityFeedQuery.ITEM_KIND))
        .contains(
            "PUBLICATION",
            "MARKETPLACE",
            "ADOPTION",
            "LOST_FOUND",
            "HOSPITAL_REVIEW",
            "GATHERING",
            "CARE_REQUEST",
            "VOLUNTEER",
            "RESOURCE");
  }

  @Test
  void itemKindThenDescendingIdBreaksTiesAcrossSources() {
    Instant tied = BASE.plusSeconds(60);
    List<Record> rows =
        page(Filter.NONE.between(tied, tied.plusSeconds(1)), null, 50).stream()
            .map(Record.class::cast)
            .toList();

    assertThat(rows)
        .extracting(
            row -> row.get(CommunityFeedQuery.CREATED_AT).toInstant(),
            row -> row.get(CommunityFeedQuery.ITEM_KIND))
        .startsWith(tuple(tied, "ADOPTION"))
        .endsWith(tuple(tied, "VOLUNTEER"));
    assertThat(rows).extracting(row -> row.get(CommunityFeedQuery.ITEM_KIND)).isSorted();
    assertThat(rows.size()).isGreaterThan(LIMIT + 1);
  }

  @Test
  void typeFiltersMatchTheView() {
    for (String type :
        List.of(
            "QA_QUESTION",
            "MARKETPLACE",
            "ADOPTION",
            "LOST_FOUND",
            "HOSPITAL_REVIEW",
            "GATHERING",
            "CARE_REQUEST",
            "VOLUNTEER",
            "WELFARE")) {
      assertThat(assertSamePages(Filter.NONE.types(Set.of(type)))).as(type).isNotEmpty();
    }
    assertSamePages(Filter.NONE.types(Set.of("ADOPTION", "FREE_BOARD", "CARE", "GATHERING")));
    assertThat(assertSamePages(Filter.NONE.types(Set.of("NO_SUCH_TYPE")))).isEmpty();
    assertThat(assertSamePages(Filter.NONE.types(Set.of()))).isEmpty();
  }

  @Test
  void animalDateBlockAndSearchFiltersMatchTheView() {
    Set<UUID> blocked = new HashSet<>(List.of(member(1), member(2)));
    while (blocked.size() < 2_000) blocked.add(UUID.randomUUID());
    Instant from = BASE.plusSeconds(120);
    Instant to = BASE.plusSeconds(420);

    List<Filter> filters =
        List.of(
            Filter.NONE.animals(Set.of("DOG")),
            Filter.NONE.animals(Set.of("CAT", "OTHER")),
            Filter.NONE.animals(Set.of()),
            Filter.NONE.between(from, to),
            Filter.NONE.between(from, null),
            Filter.NONE.between(null, to),
            Filter.NONE.blocking(blocked),
            Filter.NONE.search("Row 1", "ALL"),
            Filter.NONE.search("row 1", "TITLE"),
            Filter.NONE.search("BODY 2", "BODY"),
            Filter.NONE
                .animals(Set.of("DOG"))
                .types(Set.of("ADOPTION", "FREE_BOARD"))
                .between(from, to)
                .blocking(blocked));
    for (Filter filter : filters) {
      assertThat(assertSamePages(filter)).as(filter.toString()).isNotEmpty();
    }
    assertThat(page(Filter.NONE.blocking(blocked), null, 50))
        .extracting(row -> ((Record) row).get(CommunityFeedQuery.AUTHOR_ID))
        .doesNotContain(member(1), member(2));
  }

  @Test
  void animalCommunityFeedMatchesItsView() {
    for (String animal : List.of("CAT", "DOG")) {
      Filter community = Filter.NONE.community(animal);
      List<Record> rows = assertSamePages(community);
      assertThat(rows)
          .as(animal)
          .isNotEmpty()
          .allMatch(
              row -> animal.equals(row.get(CommunityFeedQuery.ANIMAL_INTEREST_CODE)));
      assertSamePages(community.types(Set.of("FREE_BOARD", "QA_QUESTION")));
      assertSamePages(community.blocking(Set.of(member(0))));
      assertSamePages(community.search("row 2", "ALL"));
    }
    assertThat(assertSamePages(Filter.NONE.community("SNAKE"))).isEmpty();
  }

  /** Follows the cursor of both queries to the end and returns all rows. */
  private static List<Record> assertSamePages(Filter filter) {
    List<Record> all = new ArrayList<>();
    CommunityFeedQuery.Cursor cursor = null;
    while (true) {
      List<?> actual = page(filter, cursor, LIMIT);
      assertThat(values(actual))
          .as("%s after %s", filter, cursor)
          .isEqualTo(values(viewPage(filter, cursor)));
      actual.stream().limit(LIMIT).map(Record.class::cast).forEach(all::add);
      if (actual.size() <= LIMIT) return all;
      Record last = all.getLast();
      cursor =
          new CommunityFeedQuery.Cursor(
              last.get(CommunityFeedQuery.CREATED_AT).toInstant(),
              last.get(CommunityFeedQuery.ITEM_KIND),
              last.get(CommunityFeedQuery.SOURCE_ID));
    }
  }

  private static List<List<Object>> values(List<?> rows) {
    return rows.stream().map(row -> ((Record) row).intoList()).toList();
  }

  private static List<?> page(Filter filter, CommunityFeedQuery.Cursor cursor, int limit) {
    return CommunityFeedQuery.build(
            query,
            new CommunityFeedQuery.Params(
                filter.community(),
                filter.from(),
                filter.to(),
                filter.search(),
                filter.searchField(),
                filter.animals(),
                filter.types(),
                filter.blocked(),
                cursor,
                limit))
        .fetch();
  }

  /** The straightforward query over the view, whose results the feed must reproduce. */
  private static List<?> viewPage(Filter filter, CommunityFeedQuery.Cursor cursor) {
    Condition condition = DSL.trueCondition();
    if (filter.community() != null) {
      condition =
          condition.and(CommunityFeedQuery.ANIMAL_INTEREST_CODE.eq(filter.community()));
    }
    if (filter.from() != null)
      condition = condition.and(CommunityFeedQuery.CREATED_AT.ge(utc(filter.from())));
    if (filter.to() != null)
      condition = condition.and(CommunityFeedQuery.CREATED_AT.lt(utc(filter.to())));
    if (filter.types() != null)
      condition = condition.and(CommunityFeedQuery.ITEM_TYPE.in(filter.types()));
    if (filter.animals() != null) {
      condition =
          condition.and(
              CommunityFeedQuery.ANIMAL_INTEREST_CODE
                  .isNull()
                  .or(CommunityFeedQuery.ANIMAL_INTEREST_CODE.in(filter.animals())));
    }
    if (!filter.blocked().isEmpty()) {
      condition =
          condition.and(
              CommunityFeedQuery.AUTHOR_ID
                  .isNull()
                  .or(CommunityFeedQuery.AUTHOR_ID.notIn(filter.blocked())));
    }
    if (filter.search() != null) {
      String term = "%" + filter.search().toLowerCase(java.util.Locale.ROOT) + "%";
      Condition title = CommunityFeedQuery.TITLE.likeIgnoreCase(term);
      Condition body = CommunityFeedQuery.SUMMARY.likeIgnoreCase(term);
      condition =
          condition.and(
              switch (filter.searchField()) {
                case "TITLE" -> title;
                case "BODY" -> body;
                default -> title.or(body);
              });
    }
    if (cursor != null) {
      OffsetDateTime time = utc(cursor.createdAt());
      condition =
          condition.and(
              CommunityFeedQuery.CREATED_AT
                  .lt(time)
                  .or(
                      CommunityFeedQuery.CREATED_AT
                          .eq(time)
                          .and(
                              CommunityFeedQuery.ITEM_KIND
                                  .gt(cursor.itemKind())
                                  .or(
                                      CommunityFeedQuery.ITEM_KIND
                                          .eq(cursor.itemKind())
                                          .and(
                                              CommunityFeedQuery.SOURCE_ID.lt(
                                                  cursor.sourceId()))))));
    }
    String view =
        filter.community() == null
            ? "SELECT * FROM townpet_public_feed_item"
            : "SELECT c.*, c.animal_code AS animal_interest_code FROM townpet_community_feed_item c";
    return query
        .select(
            CommunityFeedQuery.SOURCE_ID,
            CommunityFeedQuery.ITEM_KIND,
            CommunityFeedQuery.ITEM_TYPE,
            CommunityFeedQuery.TITLE,
            CommunityFeedQuery.SUMMARY,
            CommunityFeedQuery.AUTHOR_ID,
            CommunityFeedQuery.NEIGHBORHOOD_ID,
            CommunityFeedQuery.ANIMAL_INTEREST_CODE,
            CommunityFeedQuery.STATUS,
            CommunityFeedQuery.CREATED_AT,
            CommunityFeedQuery.UPDATED_AT,
            CommunityFeedQuery.TARGET_PATH)
        .from(DSL.table("(" + view + ")").as("f"))
        .where(condition)
        .orderBy(
            CommunityFeedQuery.CREATED_AT.desc(),
            CommunityFeedQuery.ITEM_KIND.asc(),
            CommunityFeedQuery.SOURCE_ID.desc())
        .limit(LIMIT + 1)
        .fetch();
  }

  private static OffsetDateTime utc(Instant value) {
    return value.atOffset(ZoneOffset.UTC);
  }

  private static UUID member(int index) {
    return UUID.fromString("00000000-0000-4000-8000-00000000020" + (1 + index));
  }

  /** Ten minutes of rows: each source has four public and hidden rows in every minute. */
  private static void seed() throws SQLException {
    String common =
        "SELECT md5('%s' || i)::uuid AS id, "
            + "('00000000-0000-4000-8000-00000000020' || (1 + i %% 3))::uuid AS author, "
            + "'Row ' || i AS title, 'Body ' || i AS body, "
            + "'2026-01-01T00:00:00Z'::timestamptz + (i / 4) * interval '1 minute' AS at, i "
            + "FROM generate_series(0, 39) i";
    try (Statement statement = connection.createStatement()) {
      statement.execute(
          "INSERT INTO publication (id, author_member_id, type, title, body, lifecycle, "
              + "animal_interest_code, created_at, updated_at) SELECT id, author, "
              + "(ARRAY['FREE_BOARD','QA_QUESTION','PET_SHOWCASE'])[1 + i % 3], title, body, "
              + "(ARRAY['ACTIVE','ACTIVE','ACTIVE','ACTIVE','DELETED','HIDDEN'])[1 + i % 6], "
              + "(ARRAY['DOG','CAT',NULL])[1 + i % 3], at, at FROM ("
              + common.formatted("publication")
              + ") s");
      statement.execute(
          "INSERT INTO market_listing (id, owner_member_id, kind, status, title, description, "
              + "created_at, updated_at) SELECT id, author, 'SHARE', "
              + "(ARRAY['AVAILABLE','RESERVED','COMPLETED'])[1 + i % 3], title, body, at, "
              + "at + interval '1 hour' FROM ("
              + common.formatted("market")
              + ") s");
      statement.execute(
          "INSERT INTO adoption_listing (id, publisher_member_id, neighborhood_id, title, "
              + "description, species, status, created_at, updated_at) SELECT id, author, "
              + "(SELECT id FROM neighborhood ORDER BY id LIMIT 1), title, body, "
              + "(ARRAY['dog','Cat','rabbit'])[1 + i % 3], "
              + "(ARRAY['OPEN','RESERVED','ADOPTED','OPEN'])[1 + i % 4], at, at FROM ("
              + common.formatted("adoption")
              + ") s");
      statement.execute(
          "INSERT INTO lost_found_alert (id, reporter_member_id, kind, status, title, "
              + "description, last_seen_at, approx_location, close_reason, created_at, updated_at) "
              + "SELECT id, author, 'LOST', (ARRAY['ACTIVE','CLOSED'])[1 + i % 2], title, body, at, "
              + "'POINT(127 37)'::geography, 'closed', at, at FROM ("
              + common.formatted("lost")
              + ") s");
      statement.execute(
          "INSERT INTO hospital_review (id, author_member_id, hospital_name, address, rating, "
              + "body, created_at, updated_at) SELECT id, author, title, 'address', 5, body, at, at "
              + "FROM ("
              + common.formatted("hospital")
              + ") s");
      statement.execute(
          "INSERT INTO gathering (id, host_member_id, title, description, location, starts_at, "
              + "capacity, status, created_at) SELECT id, author, title, body, 'Seoul', at, 5, "
              + "(ARRAY['ACTIVE','CANCELLED'])[1 + i % 2], at FROM ("
              + common.formatted("gathering")
              + ") s");
      statement.execute(
          "INSERT INTO care_request (id, requester_member_id, title, description, location, "
              + "starts_at, ends_at, status, created_at, updated_at) SELECT id, author, title, body, "
              + "'Seoul', at, at + interval '1 hour', (ARRAY['OPEN','MATCHED'])[1 + i % 2], at, at "
              + "FROM ("
              + common.formatted("care")
              + ") s");
      statement.execute(
          "INSERT INTO volunteer_opportunity (id, publisher_member_id, title, description, "
              + "organization, location, starts_at, capacity, status, created_at, updated_at) "
              + "SELECT id, author, title, body, 'TownPet', 'Seoul', at, 5, "
              + "(ARRAY['OPEN','FULL','CLOSED'])[1 + i % 3], at, at FROM ("
              + common.formatted("volunteer")
              + ") s");
      statement.execute(
          "INSERT INTO local_resource (id, kind, title, summary, content, source_name, updated_at) "
              + "SELECT id, (ARRAY['LOCAL_GUIDE','WELFARE','CARE'])[1 + i % 3], title, body, 'content', "
              + "'source', at FROM ("
              + common.formatted("resource")
              + ") s");
      // Production tags only publications, but the community view accepts every kind.
      statement.execute(
          "INSERT INTO content_animal_community (content_kind, content_id, animal_code) "
              + "SELECT f.item_kind, f.source_id, a.code FROM townpet_public_feed_item f "
              + "CROSS JOIN (VALUES ('CAT', 2), ('DOG', 3)) a(code, step) "
              + "WHERE ('x' || substr(f.source_id::text, 1, 6))::bit(24)::int % a.step = 0");
    }
  }

  private record Filter(
      String community,
      Set<String> types,
      Set<String> animals,
      Instant from,
      Instant to,
      Set<UUID> blocked,
      String search,
      String searchField) {
    static final Filter NONE = new Filter(null, null, null, null, null, Set.of(), null, "ALL");

    Filter community(String value) {
      return new Filter(value, types, animals, from, to, blocked, search, searchField);
    }

    Filter types(Set<String> value) {
      return new Filter(community, value, animals, from, to, blocked, search, searchField);
    }

    Filter animals(Set<String> value) {
      return new Filter(community, types, value, from, to, blocked, search, searchField);
    }

    Filter between(Instant start, Instant end) {
      return new Filter(community, types, animals, start, end, blocked, search, searchField);
    }

    Filter blocking(Set<UUID> value) {
      return new Filter(community, types, animals, from, to, value, search, searchField);
    }

    Filter search(String value, String field) {
      return new Filter(community, types, animals, from, to, blocked, value, field);
    }

    @Override
    public String toString() {
      return "community=%s types=%s animals=%s from=%s to=%s blocked=%d search=%s/%s"
          .formatted(
              community, types, animals, from, to, blocked.size(), search, searchField);
    }
  }
}
