package com.townpet.gathering;

import com.townpet.common.ModeratedTable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
class GatheringModeration extends ModeratedTable {
  GatheringModeration(JdbcTemplate jdbc) {
    super(jdbc, "GATHERING", "gathering", "host_member_id", "title", "description");
  }
}
