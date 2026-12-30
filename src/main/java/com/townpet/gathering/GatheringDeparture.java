package com.townpet.gathering;

import com.townpet.member.api.MemberDeparture;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** An upcoming gathering the member hosts or joined keeps the member from leaving. */
@Component
class GatheringDeparture implements MemberDeparture {
  private final JdbcTemplate jdbc;
  private final Clock clock;

  GatheringDeparture(JdbcTemplate jdbc, Clock clock) {
    this.jdbc = jdbc;
    this.clock = clock;
  }

  @Override
  public List<OpenActivity> openActivities(UUID memberId) {
    return jdbc.query(
        "SELECT g.id, g.title FROM gathering g WHERE g.hidden_at IS NULL AND g.status = 'ACTIVE' AND g.starts_at > ?"
            + " AND (g.host_member_id = ? OR EXISTS (SELECT 1 FROM gathering_participant p"
            + " WHERE p.gathering_id = g.id AND p.member_id = ?)) ORDER BY g.starts_at, g.id",
        (row, number) ->
            new OpenActivity(Kind.GATHERING, row.getObject("id", UUID.class), row.getString("title")),
        Timestamp.from(Instant.now(clock)),
        memberId,
        memberId);
  }
}
