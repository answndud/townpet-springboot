package com.townpet.engagement;

import com.townpet.engagement.api.ContactPartners;
import com.townpet.member.api.MemberDeparture;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** Saved posts and agreed contacts are private, so they go. Comments and likes stay. */
@Component
class EngagementDeparture implements MemberDeparture {
  private final JdbcTemplate jdbc;

  private final ContactPartners partners;

  EngagementDeparture(JdbcTemplate jdbc, ContactPartners partners) {
    this.partners = partners;
    this.jdbc = jdbc;
  }

  @Override
  public void onDeparture(UUID memberId) {
    jdbc.update("DELETE FROM engagement_bookmark WHERE member_id = ?", memberId);
    partners.forget(memberId);
  }
}
