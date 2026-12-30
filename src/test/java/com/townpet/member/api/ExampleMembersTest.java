package com.townpet.member.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.townpet.support.PostgresTestContainer;
import java.util.UUID;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

@Tag("integration")
class ExampleMembersTest {
  private static final UUID EXAMPLE = UUID.fromString("00000000-0000-4000-8000-000000000201");
  private static final UUID REAL = UUID.fromString("00000000-0000-4000-8000-000000009901");
  private static JdbcTemplate jdbc;

  @BeforeAll
  static void migrate() {
    PostgresTestContainer.Database database = PostgresTestContainer.migrated();
    jdbc =
        new JdbcTemplate(
            new DriverManagerDataSource(database.url(), database.username(), database.password()));
    jdbc.update(
        "INSERT INTO member_account (id, email, nickname) VALUES (?, 'real@example.test', 'real')",
        REAL);
  }

  @Test
  void onlyExampleAccountsAreRefusedWhileDemoDataIsOff() {
    ExampleMembers examples = new ExampleMembers(jdbc, false);

    assertThat(examples.ids()).contains(EXAMPLE).doesNotContain(REAL);
    assertThatThrownBy(() -> examples.requireReal(EXAMPLE))
        .isInstanceOf(ExampleMembers.ExamplePostException.class);
    assertThatCode(() -> examples.requireReal(REAL)).doesNotThrowAnyException();
  }

  @Test
  void nobodyIsRefusedWhileDemoDataIsOn() {
    ExampleMembers examples = new ExampleMembers(jdbc, true);

    assertThat(examples.ids()).isEmpty();
    assertThatCode(() -> examples.requireReal(EXAMPLE)).doesNotThrowAnyException();
  }
}
