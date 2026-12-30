package com.townpet.member.api;

import com.townpet.common.DomainProblemException;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * The accounts that wrote the example posts. Nobody can sign in to them while demo data is off, so
 * nobody would answer an application either. Where demo data is on they are ordinary members.
 */
@Component
public class ExampleMembers {
  private final JdbcTemplate jdbc;
  private final boolean demoDataEnabled;

  ExampleMembers(
      JdbcTemplate jdbc, @Value("${townpet.demo-data.enabled:false}") boolean demoDataEnabled) {
    this.jdbc = jdbc;
    this.demoDataEnabled = demoDataEnabled;
  }

  public List<UUID> ids() {
    if (demoDataEnabled) return List.of();
    return jdbc.queryForList(
        "SELECT id FROM member_account WHERE lower(email) LIKE '%@townpet.local' ORDER BY id",
        UUID.class);
  }

  /** Call before a member applies to, joins or reports on a post of {@code author}. */
  public void requireReal(UUID author) {
    if (ids().contains(author)) throw new ExamplePostException();
  }

  static final class ExamplePostException extends DomainProblemException {
    ExamplePostException() {
      super(HttpStatus.CONFLICT, "EXAMPLE_POST");
    }
  }
}
