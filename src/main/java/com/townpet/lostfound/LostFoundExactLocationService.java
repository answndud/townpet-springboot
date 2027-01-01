package com.townpet.lostfound;

import com.townpet.common.UuidV7;
import com.townpet.relationship.api.BlockDirectory;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class LostFoundExactLocationService {
  private final JdbcTemplate jdbc;
  private final BlockDirectory blocks;

  LostFoundExactLocationService(JdbcTemplate jdbc, BlockDirectory blocks) {
    this.blocks = blocks;
    this.jdbc = jdbc;
  }

  /** Only while the animal is being looked for: afterwards nobody needs to know the place. */
  @Transactional
  Optional<ExactLocation> getForAlertOwner(UUID sightingId, UUID viewerMemberId) {
    return jdbc
        .query(
            "SELECT s.id, s.reporter_member_id, ST_Y(s.exact_location::geometry) AS latitude, "
                + "ST_X(s.exact_location::geometry) AS longitude "
                + "FROM lost_found_sighting_report s "
                + "JOIN lost_found_alert a ON a.id = s.alert_id "
                + "WHERE s.id = ? AND a.reporter_member_id = ? AND a.hidden_at IS NULL "
                + "AND a.status = 'ACTIVE' "
                + "AND s.hidden_at IS NULL AND s.deleted_at IS NULL AND s.exact_location IS NOT NULL",
            (rs, rowNum) ->
                new ExactLocation(
                    rs.getObject("id", UUID.class),
                    rs.getObject("reporter_member_id", UUID.class),
                    rs.getDouble("latitude"),
                    rs.getDouble("longitude")),
            sightingId,
            viewerMemberId)
        .stream()
        .findFirst()
        .filter(location -> !blocks.isBlocked(viewerMemberId, location.reporterMemberId()))
        .map(
            location -> {
              jdbc.update(
                  "INSERT INTO lost_found_location_access_audit "
                      + "(id, sighting_id, viewer_member_id) VALUES (?, ?, ?)",
                  UuidV7.randomUuid(),
                  sightingId,
                  viewerMemberId);
              return location;
            });
  }

  record ExactLocation(
      UUID sightingId, UUID reporterMemberId, double latitude, double longitude) {}
}
