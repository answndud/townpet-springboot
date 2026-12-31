package com.townpet.lostfound;

import com.townpet.common.DeletableTable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
class LostFoundModeration extends DeletableTable {
  LostFoundModeration(JdbcTemplate jdbc) {
    super(jdbc, "LOST_FOUND", "lost_found_alert", "reporter_member_id", "title", "description");
  }
}
