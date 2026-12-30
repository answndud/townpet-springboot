package com.townpet.care;

import com.townpet.common.ModeratedTable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
class CareRequestModeration extends ModeratedTable {
  CareRequestModeration(JdbcTemplate jdbc) {
    super(jdbc, "CARE_REQUEST", "care_request", "requester_member_id", "title", "description");
  }
}
