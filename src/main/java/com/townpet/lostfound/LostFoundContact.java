package com.townpet.lostfound;

import com.townpet.engagement.api.ContactPost;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
class LostFoundContact extends ContactPost {
  LostFoundContact(JdbcTemplate jdbc) {
    super(
        jdbc,
        Kind.LOST_FOUND,
        "lost_found_alert",
        "reporter_member_id",
        "status = 'ACTIVE'",
        "/lost-found/");
  }
}
