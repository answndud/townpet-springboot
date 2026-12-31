package com.townpet.welfare;

import com.townpet.common.DeletableTable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
class AdoptionModeration extends DeletableTable {
  AdoptionModeration(JdbcTemplate jdbc) {
    super(jdbc, "ADOPTION", "adoption_listing", "publisher_member_id", "title", "description");
  }
}
