package com.townpet.publication;

import static org.assertj.core.api.Assertions.assertThat;

import com.townpet.support.PostgresTestContainer;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationVersion;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("integration")
class ExamplePostMigrationTest {
  private static final PostgresTestContainer.Database DATABASE = PostgresTestContainer.empty();
  private static final String DEMO = "00000000-0000-4000-8000-000000000201";
  private static final String TWIN_1 = "00000000-0000-4000-8000-00000000d201";
  private static final String TWIN_2 = "00000000-0000-4000-8000-00000000d202";

  @Test
  void onlyExamplesChangeAndMembersKeepWhatTheyDid() throws SQLException {
    try (Connection connection = DATABASE.open();
        Statement sql = connection.createStatement()) {
      migrateTo(MigrationVersion.fromVersion("97"));
      sql.execute(
          "INSERT INTO member_account (id, email, nickname)"
              + " SELECT md5('voter' || n)::uuid, 'voter-' || n || '@townpet.local', 'voter' || n"
              + " FROM generate_series(1, 20) n"
              + " UNION ALL SELECT md5('real' || n)::uuid, 'real-' || n || '@example.com', 'real' || n"
              + " FROM generate_series(1, 3) n");
      sql.execute(
          "INSERT INTO gathering (id, host_member_id, title, description, location, starts_at, capacity)"
              + " VALUES ('" + TWIN_1 + "', '" + DEMO + "', '망원 한강 저녁 산책 데모', 'd', 'l', now(), 8),"
              + " ('" + TWIN_2 + "', '" + DEMO + "', '회원이 바꾼 제목 데모', 'd', 'l', now(), 8)");
      // A member has joined the second of the older two, so that one has to stay.
      sql.execute(
          "INSERT INTO gathering_participant (id, gathering_id, member_id, joined_at)"
              + " VALUES (gen_random_uuid(), '0198f342-13d7-7000-8000-000000000402', md5('real1')::uuid, now())");
      // Views, likes of examples, likes of members: an example with 10 views, one with 1, a member's.
      post(sql, "a", "'" + DEMO + "'", 10, 20, 2);
      post(sql, "b", "'" + DEMO + "'", 1, 20, 3);
      post(sql, "c", "md5('real1')::uuid", 1, 20, 0);

      migrateTo(MigrationVersion.LATEST);

      assertThat(value(sql, "SELECT title FROM gathering WHERE id = '" + TWIN_1 + "'"))
          .isEqualTo("망원 한강 저녁 산책");
      assertThat(value(sql, "SELECT title FROM gathering WHERE id = '" + TWIN_2 + "'"))
          .isEqualTo("회원이 바꾼 제목 데모");
      assertThat(value(sql, "SELECT string_agg(right(id::text, 3), ',') FROM gathering WHERE hidden_at IS NOT NULL"))
          .isEqualTo("401");
      assertThat(likes(sql, "a")).isEqualTo("7/2");
      assertThat(likes(sql, "b")).isEqualTo("3/3");
      assertThat(likes(sql, "c")).isEqualTo("20/0");
    }
  }

  private static void post(
      Statement sql, String name, String author, int views, int examples, int members)
      throws SQLException {
    String id = "md5('" + name + "')::uuid";
    sql.execute(
        "INSERT INTO publication (id, author_member_id, type, title, body, lifecycle, created_at, updated_at, version)"
            + " VALUES (" + id + ", " + author + ", 'FREE_BOARD', 't', 'b', 'ACTIVE', now(), now(), 0)");
    sql.execute("INSERT INTO publication_metric VALUES (" + id + ", " + views + ")");
    sql.execute(
        "INSERT INTO engagement_reaction (id, publication_id, author_member_id, type, created_at)"
            + " SELECT gen_random_uuid(), " + id + ", md5('voter' || n)::uuid, 'LIKE', now()"
            + " FROM generate_series(1, " + examples + ") n"
            + " UNION ALL SELECT gen_random_uuid(), " + id + ", md5('real' || n)::uuid, 'LIKE', now()"
            + " FROM generate_series(1, " + members + ") n");
  }

  /** The count people see, and how many of those likes are members'. */
  private static String likes(Statement sql, String name) throws SQLException {
    return value(
        sql,
        "SELECT (SELECT like_count FROM engagement_like_count WHERE publication_id = md5('"
            + name
            + "')::uuid) || '/' || count(*) FROM engagement_reaction r"
            + " JOIN member_account m ON m.id = r.author_member_id"
            + " WHERE r.publication_id = md5('"
            + name
            + "')::uuid AND m.email LIKE '%@example.com'");
  }

  private static String value(Statement sql, String query) throws SQLException {
    try (ResultSet row = sql.executeQuery(query)) {
      row.next();
      return row.getString(1);
    }
  }

  private static void migrateTo(MigrationVersion target) {
    Flyway.configure()
        .dataSource(DATABASE.url(), DATABASE.username(), DATABASE.password())
        .locations("classpath:db/migration")
        .target(target)
        .load()
        .migrate();
  }
}
