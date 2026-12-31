package com.townpet.lostfound;

import com.townpet.common.ModeratedTable;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Component;

@Component
class SightingModeration extends ModeratedTable {
  private final JdbcTemplate jdbc;

  SightingModeration(JdbcTemplate jdbc) {
    super(
        jdbc,
        "SIGHTING",
        "lost_found_sighting_report",
        "reporter_member_id",
        "'목격 제보'",
        "description");
    this.jdbc = jdbc;
  }

  @Override
  protected String existsCondition() {
    return "deleted_at IS NULL";
  }

  @Override
  protected String publicCondition() {
    return "EXISTS (SELECT 1 FROM lost_found_alert a"
        + " WHERE a.id = lost_found_sighting_report.alert_id AND a.hidden_at IS NULL)";
  }

  @Override
  @Nullable
  public String path(UUID id) {
    return jdbc
        .queryForList(
            "SELECT alert_id FROM lost_found_sighting_report WHERE id = ?", UUID.class, id)
        .stream()
        .findFirst()
        .map(alert -> "/lost-found/" + alert + "#sighting-" + id)
        .orElse(null);
  }
}
