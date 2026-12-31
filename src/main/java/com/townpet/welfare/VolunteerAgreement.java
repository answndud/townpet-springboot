package com.townpet.welfare;

import com.townpet.relationship.api.ContactAgreement;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** An accepted application, by its id, until a week after the activity started: nobody marks its end. */
@Component
class VolunteerAgreement implements ContactAgreement {
  private static final Duration AFTER_START = Duration.ofDays(7);

  private final JdbcTemplate jdbc;
  private final Clock clock;

  VolunteerAgreement(JdbcTemplate jdbc, Clock clock) {
    this.jdbc = jdbc;
    this.clock = clock;
  }

  @Override
  public Kind kind() {
    return Kind.VOLUNTEER;
  }

  @Override
  public Optional<Parties> find(UUID id) {
    return jdbc
        .query(
            "SELECT o.publisher_member_id AS owner_id, a.applicant_member_id AS partner_id, o.title,"
                + " o.id AS post_id FROM volunteer_application a"
                + " JOIN volunteer_opportunity o ON o.id = a.opportunity_id"
                + " WHERE a.id = ? AND a.status = 'ACCEPTED' AND o.status <> 'CLOSED'"
                + " AND o.hidden_at IS NULL AND o.starts_at > ?",
            (row, index) ->
                new Parties(
                    row.getObject("owner_id", UUID.class),
                    row.getObject("partner_id", UUID.class),
                    row.getString("title"),
                    "/volunteer/" + row.getObject("post_id", UUID.class)),
            id,
            Timestamp.from(Instant.now(clock).minus(AFTER_START)))
        .stream()
        .findFirst();
  }
}
