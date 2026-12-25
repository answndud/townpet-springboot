package com.townpet.engagement;

import com.townpet.member.api.MemberDeparture;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** Saved posts are private, so they go. Comments and likes stay. */
@Component
class EngagementDeparture implements MemberDeparture {
  private final JdbcTemplate jdbc;

  EngagementDeparture(JdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public void onDeparture(UUID memberId) {
    jdbc.update("DELETE FROM engagement_bookmark WHERE member_id = ?", memberId);
  }
}
