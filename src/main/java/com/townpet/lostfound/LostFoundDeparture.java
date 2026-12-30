package com.townpet.lostfound;

import com.townpet.member.api.MemberDeparture;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** An active lost or found report keeps the member from leaving. */
@Component
class LostFoundDeparture implements MemberDeparture {
  private final JdbcTemplate jdbc;

  LostFoundDeparture(JdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public List<OpenActivity> openActivities(UUID memberId) {
    return jdbc.query(
        "SELECT id, title FROM lost_found_alert WHERE hidden_at IS NULL AND reporter_member_id = ?"
            + " AND status = 'ACTIVE' ORDER BY created_at, id",
        (row, number) ->
            new OpenActivity(Kind.LOST_FOUND_ALERT, row.getObject("id", UUID.class), row.getString("title")),
        memberId);
  }
}
