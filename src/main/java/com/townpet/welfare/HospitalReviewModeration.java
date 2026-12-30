package com.townpet.welfare;

import com.townpet.common.ModeratedTable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
class HospitalReviewModeration extends ModeratedTable {
  HospitalReviewModeration(JdbcTemplate jdbc) {
    super(jdbc, "HOSPITAL_REVIEW", "hospital_review", "author_member_id", "hospital_name", "body");
  }
}
