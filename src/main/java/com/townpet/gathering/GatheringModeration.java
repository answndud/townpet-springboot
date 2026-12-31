package com.townpet.gathering;

import com.townpet.common.DeletableTable;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
class GatheringModeration extends DeletableTable {
  private final JdbcTemplate jdbc;

  GatheringModeration(JdbcTemplate jdbc) {
    super(jdbc, "GATHERING", "gathering", "host_member_id", "title", "description");
    this.jdbc = jdbc;
  }

  @Override
  public Set<UUID> involvedMembers(UUID id) {
    return Set.copyOf(
        jdbc.queryForList(
            "SELECT p.member_id FROM gathering_participant p"
                + " JOIN gathering g ON g.id = p.gathering_id"
                + " WHERE g.id = ? AND p.member_id <> g.host_member_id"
                + " AND g.status = 'ACTIVE' AND g.starts_at > CURRENT_TIMESTAMP",
            UUID.class,
            id));
  }
}
