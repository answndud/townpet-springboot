package com.townpet.welfare;

import com.townpet.common.ModeratedTable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
class VolunteerModeration extends ModeratedTable {
  VolunteerModeration(JdbcTemplate jdbc) {
    super(jdbc, "VOLUNTEER", "volunteer_opportunity", "publisher_member_id", "title", "description");
  }
}
