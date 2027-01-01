package com.townpet.welfare;

import com.townpet.common.DeletableTable;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
class AdoptionModeration extends DeletableTable {
  private final JdbcTemplate jdbc;

  AdoptionModeration(JdbcTemplate jdbc) {
    super(jdbc, "ADOPTION", "adoption_listing", "publisher_member_id", "title", "description");
    this.jdbc = jdbc;
  }

  @Override
  public Set<UUID> involvedMembers(UUID id) {
    return Set.copyOf(
        jdbc.queryForList(
            "SELECT contact_member_id FROM adoption_listing"
                + " WHERE id = ? AND contact_member_id IS NOT NULL",
            UUID.class,
            id));
  }
}
