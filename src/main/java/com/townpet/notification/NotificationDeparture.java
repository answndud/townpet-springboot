package com.townpet.notification;

import com.townpet.member.api.MemberDeparture;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** Nobody can read these notifications any more. */
@Component
class NotificationDeparture implements MemberDeparture {
  private final JdbcTemplate jdbc;

  NotificationDeparture(JdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public void onDeparture(UUID memberId) {
    jdbc.update("DELETE FROM notification WHERE recipient_member_id = ?", memberId);
  }
}
