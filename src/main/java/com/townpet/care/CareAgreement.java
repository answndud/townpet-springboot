package com.townpet.care;

import com.townpet.relationship.api.ContactAgreement;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** A care assignment that has not ended, by its own id. */
@Component
class CareAgreement implements ContactAgreement {
  private final JdbcTemplate jdbc;

  CareAgreement(JdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public Kind kind() {
    return Kind.CARE;
  }

  @Override
  public Optional<Parties> find(UUID id) {
    return jdbc
        .query(
            "SELECT r.requester_member_id AS owner_id, a.caregiver_member_id AS partner_id, r.title,"
                + " r.id AS post_id FROM care_assignment a JOIN care_request r ON r.id = a.request_id"
                + " WHERE a.id = ? AND a.status IN ('MATCHED', 'IN_PROGRESS') AND r.hidden_at IS NULL",
            (row, index) ->
                new Parties(
                    row.getObject("owner_id", UUID.class),
                    row.getObject("partner_id", UUID.class),
                    row.getString("title"),
                    "/care/" + row.getObject("post_id", UUID.class)),
            id)
        .stream()
        .findFirst();
  }
}
