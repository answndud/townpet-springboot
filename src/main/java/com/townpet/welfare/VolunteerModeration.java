package com.townpet.welfare;

import com.townpet.common.DeletableTable;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
class VolunteerModeration extends DeletableTable {
  private final JdbcTemplate jdbc;

  VolunteerModeration(JdbcTemplate jdbc) {
    super(jdbc, "VOLUNTEER", "volunteer_opportunity", "publisher_member_id", "title", "description");
    this.jdbc = jdbc;
  }

  @Override
  public Set<UUID> involvedMembers(UUID id) {
    return Set.copyOf(
        jdbc.queryForList(
            "SELECT a.applicant_member_id FROM volunteer_application a"
                + " JOIN volunteer_opportunity o ON o.id = a.opportunity_id"
                + " WHERE o.id = ? AND a.applicant_member_id <> o.publisher_member_id"
                + " AND a.status IN ('PENDING', 'ACCEPTED')"
                + " AND o.status IN ('OPEN', 'FULL') AND o.starts_at > CURRENT_TIMESTAMP",
            UUID.class,
            id));
  }
}
