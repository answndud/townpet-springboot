package com.townpet.platform;

import static org.assertj.core.api.Assertions.assertThat;

import com.townpet.support.PostgresTestContainer;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("integration")
class DatabaseBaselineTest {

  /** Every migration ran on an empty database; a failing one stops every database test. */
  @Test
  void migrationsSeedAndBackfillTheDemoAccounts() throws SQLException {
    try (Connection connection = PostgresTestContainer.migrated().open();
        Statement statement = connection.createStatement()) {
      assertThat(count(statement, "identity_credential WHERE role = 'MODERATOR'")).isEqualTo(1);
      assertThat(count(statement, "identity_credential WHERE lifecycle_locked = TRUE")).isEqualTo(4);
      assertThat(count(statement, "identity_credential WHERE email_verified_at IS NOT NULL"))
          .isEqualTo(4);
      assertThat(count(statement, "neighborhood")).isGreaterThanOrEqualTo(2);
    }
  }

  private static int count(Statement statement, String from) throws SQLException {
    try (ResultSet result = statement.executeQuery("SELECT COUNT(*) FROM " + from)) {
      assertThat(result.next()).isTrue();
      return result.getInt(1);
    }
  }
}
