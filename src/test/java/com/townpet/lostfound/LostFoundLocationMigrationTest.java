package com.townpet.lostfound;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationVersion;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

@Testcontainers
@Tag("integration")
class LostFoundLocationMigrationTest {

  @Container
  static final PostgreSQLContainer<?> POSTGRES =
      new PostgreSQLContainer<>(
              DockerImageName.parse("postgis/postgis:18-3.6").asCompatibleSubstituteFor("postgres"))
          .withDatabaseName("townpet")
          .withUsername("townpet_app")
          .withPassword("townpet_local_dev");

  @Test
  void existingPublicLocationsAreSnappedAndExactLocationsAreKept() throws SQLException {
    try (Connection connection = POSTGRES.createConnection("");
        Statement statement = connection.createStatement()) {
      statement.execute("CREATE EXTENSION IF NOT EXISTS postgis");
      statement.execute("CREATE EXTENSION IF NOT EXISTS citext");
      migrateTo(MigrationVersion.fromVersion("69"));
      statement.execute(
          "INSERT INTO lost_found_alert "
              + "(id, reporter_member_id, kind, title, description, last_seen_at, approx_location) "
              + "VALUES ('00000000-0000-4000-8000-000000007001', "
              + "'00000000-0000-4000-8000-000000000201', 'LOST', 't', 'd', now(), "
              + "ST_SetSRID(ST_MakePoint(126.9779692, 37.5665351), 4326)::geography)");
      statement.execute(
          "INSERT INTO lost_found_sighting_report "
              + "(id, alert_id, reporter_member_id, seen_at, description, approx_location, "
              + "exact_location, visibility) "
              + "VALUES ('00000000-0000-4000-8000-000000007002', "
              + "'00000000-0000-4000-8000-000000007001', "
              + "'00000000-0000-4000-8000-000000000201', now(), 'd', "
              + "ST_SetSRID(ST_MakePoint(126.9121, 37.5513), 4326)::geography, "
              + "ST_SetSRID(ST_MakePoint(126.9123, 37.5512), 4326)::geography, "
              + "'OWNER_ONLY_EXACT')");

      migrateTo(MigrationVersion.LATEST);

      assertThat(point(statement, "approx_location", "lost_found_alert"))
          .containsExactly(37.5675, 126.9775);
      assertThat(point(statement, "approx_location", "lost_found_sighting_report"))
          .containsExactly(37.5525, 126.9125);
      assertThat(point(statement, "exact_location", "lost_found_sighting_report"))
          .containsExactly(37.5512, 126.9123);
    }
  }

  private static void migrateTo(MigrationVersion target) {
    Flyway.configure()
        .dataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())
        .locations("classpath:db/migration")
        .target(target)
        .load()
        .migrate();
  }

  private static double[] point(Statement statement, String column, String table)
      throws SQLException {
    try (ResultSet row =
        statement.executeQuery(
            "SELECT ST_Y(" + column + "::geometry), ST_X(" + column + "::geometry) FROM " + table)) {
      row.next();
      return new double[] {row.getDouble(1), row.getDouble(2)};
    }
  }
}
