package com.townpet.welfare;

import com.townpet.engagement.api.ContactPost;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
class AdoptionContact extends ContactPost {
  AdoptionContact(JdbcTemplate jdbc) {
    super(
        jdbc,
        Kind.ADOPTION,
        "adoption_listing",
        "publisher_member_id",
        "status IN ('OPEN', 'RESERVED')",
        "/adoptions/");
  }
}
