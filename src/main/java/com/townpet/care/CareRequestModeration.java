package com.townpet.care;

import com.townpet.common.DeletableTable;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
class CareRequestModeration extends DeletableTable {
  private final JdbcTemplate jdbc;

  CareRequestModeration(JdbcTemplate jdbc) {
    super(jdbc, "CARE_REQUEST", "care_request", "requester_member_id", "title", "description");
    this.jdbc = jdbc;
  }

  @Override
  public String notificationType() {
    return "CARE";
  }

  @Override
  protected boolean inProgress(UUID id) {
    return Boolean.TRUE.equals(
        jdbc.queryForObject(
            "SELECT EXISTS (SELECT 1 FROM care_assignment"
                + " WHERE request_id = ? AND status IN ('MATCHED', 'IN_PROGRESS'))",
            Boolean.class,
            id));
  }

  @Override
  public Set<UUID> involvedMembers(UUID id) {
    return Set.copyOf(
        jdbc.queryForList(
            "SELECT a.applicant_member_id FROM care_application a"
                + " JOIN care_request r ON r.id = a.request_id"
                + " WHERE r.id = ? AND r.status = 'OPEN' AND r.starts_at > CURRENT_TIMESTAMP"
                + " AND a.status = 'PENDING'"
                + " UNION SELECT caregiver_member_id FROM care_assignment"
                + " WHERE request_id = ? AND status IN ('MATCHED', 'IN_PROGRESS')",
            UUID.class,
            id,
            id));
  }
}
