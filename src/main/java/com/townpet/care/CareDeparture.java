package com.townpet.care;

import com.townpet.member.api.MemberDeparture;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** An open care request or an unfinished assignment keeps the member from leaving. */
@Component
class CareDeparture implements MemberDeparture {
  private final JdbcTemplate jdbc;
  private final Clock clock;

  CareDeparture(JdbcTemplate jdbc, Clock clock) {
    this.jdbc = jdbc;
    this.clock = clock;
  }

  @Override
  public List<OpenActivity> openActivities(UUID memberId) {
    return jdbc.query(
        "SELECT r.id, r.title FROM care_request r"
            + " LEFT JOIN care_assignment a ON a.request_id = r.id"
            + " AND a.status IN ('MATCHED', 'IN_PROGRESS')"
            + " WHERE r.hidden_at IS NULL"
            + " AND ((r.requester_member_id = ? AND r.status = 'OPEN' AND r.starts_at > ?)"
            + " OR (a.id IS NOT NULL"
            + " AND (r.requester_member_id = ? OR a.caregiver_member_id = ?)))"
            + " ORDER BY r.starts_at, r.id",
        (row, number) ->
            new OpenActivity(Kind.CARE_REQUEST, row.getObject("id", UUID.class), row.getString("title")),
        memberId,
        Timestamp.from(Instant.now(clock)),
        memberId,
        memberId);
  }

  /** Takes back the applications that nobody has answered, or that could wait for an answer again. */
  @Override
  public void onDeparture(UUID memberId) {
    jdbc.update(
        "UPDATE care_application SET status = 'WITHDRAWN', auto_declined = FALSE, updated_at = ?,"
            + " version = version + 1"
            + " WHERE applicant_member_id = ? AND (status = 'PENDING' OR auto_declined)",
        Timestamp.from(Instant.now(clock)),
        memberId);
  }
}
