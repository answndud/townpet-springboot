package com.townpet.lostfound;

import com.townpet.common.DeletableTable;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
class LostFoundModeration extends DeletableTable {
  private final JdbcTemplate jdbc;

  LostFoundModeration(JdbcTemplate jdbc) {
    super(jdbc, "LOST_FOUND", "lost_found_alert", "reporter_member_id", "title", "description");
    this.jdbc = jdbc;
  }

  @Override
  public Set<UUID> involvedMembers(UUID id) {
    return Set.copyOf(
        jdbc.queryForList(
            "SELECT contact_member_id FROM lost_found_alert"
                + " WHERE id = ? AND contact_member_id IS NOT NULL",
            UUID.class,
            id));
  }
}
