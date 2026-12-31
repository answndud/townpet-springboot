package com.townpet.lostfound;

import com.townpet.common.DomainProblemException;
import com.townpet.common.UuidV7;
import com.townpet.member.api.ExampleMembers;
import com.townpet.notification.api.NotificationEvent;
import com.townpet.relationship.api.BlockDirectory;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class LostFoundSightingService {
  /** What anyone may read. */
  private static final String SELECT =
      """
      SELECT s.id, s.alert_id, s.reporter_member_id, s.seen_at, s.description,
             ST_Y(s.approx_location::geometry) AS latitude,
             ST_X(s.approx_location::geometry) AS longitude, s.created_at, s.version
      FROM lost_found_sighting_report s JOIN lost_found_alert a ON a.id = s.alert_id
      WHERE a.hidden_at IS NULL AND s.hidden_at IS NULL AND s.deleted_at IS NULL
      """;

  private final JdbcTemplate jdbc;
  private final LostFoundAlertService alerts;
  private final ApplicationEventPublisher events;
  private final ExampleMembers examples;
  private final BlockDirectory blocks;
  private final Clock clock;

  LostFoundSightingService(
      JdbcTemplate jdbc,
      LostFoundAlertService alerts,
      ApplicationEventPublisher events,
      ExampleMembers examples,
      Clock clock,
      BlockDirectory blocks) {
    this.blocks = blocks;
    this.clock = clock;
    this.jdbc = jdbc;
    this.alerts = alerts;
    this.events = events;
    this.examples = examples;
  }

  @Transactional
  SightingView create(
      UUID reporterMemberId,
      UUID alertId,
      Instant seenAt,
      String description,
      double latitude,
      double longitude,
      Double exactLatitude,
      Double exactLongitude) {
    if ((exactLatitude == null) != (exactLongitude == null)) {
      throw new IllegalArgumentException("Exact latitude and longitude must be provided together");
    }
    alerts.requirePast(seenAt);
    LostFoundAlertService.AlertView alert =
        alerts.find(alertId).orElseThrow(LostFoundAlertNotFoundException::new);
    if (blocks.isBlocked(reporterMemberId, alert.reporterMemberId())) {
      throw new LostFoundAlertNotFoundException();
    }
    examples.requireReal(alert.reporterMemberId());
    if (alert.status() != LostFoundAlertStatus.ACTIVE) {
      throw new LostFoundAlertStateException();
    }
    UUID id = UuidV7.randomUuid();
    jdbc.update(
        "INSERT INTO lost_found_sighting_report "
            + "(id, alert_id, reporter_member_id, seen_at, description, approx_location, "
            + "exact_location, visibility) "
            + "VALUES (?, ?, ?, ?, ?, ST_SetSRID(ST_MakePoint(?, ?), 4326)::geography, "
            // ST_MakePoint is null for null input and, unlike "? IS NULL", gives the parameters a type.
            + "ST_SetSRID(ST_MakePoint(?, ?), 4326)::geography, ?)",
        id,
        alertId,
        reporterMemberId,
        Timestamp.from(seenAt),
        description.trim(),
        LostFoundAlertService.approximate(longitude),
        LostFoundAlertService.approximate(latitude),
        exactLongitude,
        exactLatitude,
        exactLatitude == null ? "PUBLIC_APPROXIMATE" : "OWNER_ONLY_EXACT");
    events.publishEvent(
        new NotificationEvent(
            alert.reporterMemberId(),
            UuidV7.randomUuid(),
            reporterMemberId,
            "SIGHTING",
            "새 목격 제보가 도착했습니다",
            "찾습니다 글에 새로운 목격 제보가 등록되었습니다.",
            "/lost-found/" + alertId));
    return find(id).orElseThrow();
  }

  /** A null point keeps the place, the exact one included. */
  @Transactional
  SightingView update(
      UUID memberId,
      UUID id,
      long version,
      Instant seenAt,
      String description,
      @Nullable Double latitude,
      @Nullable Double longitude) {
    alerts.requirePast(seenAt);
    SightingView current = requireOwn(memberId, id);
    if (alerts.find(current.alertId()).orElseThrow(LostFoundSightingNotFoundException::new).status()
        != LostFoundAlertStatus.ACTIVE) {
      throw new LostFoundAlertStateException();
    }
    int updated =
        jdbc.update(
            "UPDATE lost_found_sighting_report SET seen_at = ?, description = ?,"
                + " version = version + 1"
                + " WHERE id = ? AND version = ? AND hidden_at IS NULL AND deleted_at IS NULL",
            Timestamp.from(seenAt),
            description.trim(),
            id,
            version);
    if (updated != 1) throw new LostFoundAlertStateException();
    if (latitude != null && longitude != null) {
      jdbc.update(
          "UPDATE lost_found_sighting_report SET"
              + " approx_location = ST_SetSRID(ST_MakePoint(?, ?), 4326)::geography,"
              + " exact_location = NULL, visibility = 'PUBLIC_APPROXIMATE' WHERE id = ?",
          LostFoundAlertService.approximate(longitude),
          LostFoundAlertService.approximate(latitude),
          id);
    }
    return find(id).orElseThrow();
  }

  /** The row stays for the access audit, without the exact place. */
  @Transactional
  void delete(UUID memberId, UUID id) {
    requireOwn(memberId, id);
    jdbc.update(
        "UPDATE lost_found_sighting_report SET deleted_at = ?, exact_location = NULL,"
            + " visibility = 'PUBLIC_APPROXIMATE' WHERE id = ? AND deleted_at IS NULL",
        Timestamp.from(Instant.now(clock)),
        id);
  }

  private SightingView requireOwn(UUID memberId, UUID id) {
    SightingView sighting = find(id).orElseThrow(LostFoundSightingNotFoundException::new);
    if (!sighting.reporterMemberId().equals(memberId)) throw new LostFoundAlertOwnershipException();
    return sighting;
  }

  @Transactional(readOnly = true)
  Optional<SightingView> find(UUID id) {
    return jdbc.query(SELECT + " AND s.id = ?", (row, index) -> view(row), id).stream().findFirst();
  }

  @Transactional(readOnly = true)
  List<SightingView> listForAlert(UUID alertId, int limit) {
    if (alerts.find(alertId).isEmpty()) {
      throw new LostFoundAlertNotFoundException();
    }
    return jdbc.query(
        SELECT + " AND s.alert_id = ? ORDER BY s.seen_at DESC, s.id DESC LIMIT ?",
        (row, index) -> view(row),
        alertId,
        limit);
  }

  private static SightingView view(ResultSet row) throws SQLException {
    return new SightingView(
        row.getObject("id", UUID.class),
        row.getObject("alert_id", UUID.class),
        row.getObject("reporter_member_id", UUID.class),
        row.getTimestamp("seen_at").toInstant(),
        row.getString("description"),
        row.getDouble("latitude"),
        row.getDouble("longitude"),
        row.getTimestamp("created_at").toInstant(),
        row.getLong("version"));
  }

  record SightingView(
      UUID id,
      UUID alertId,
      UUID reporterMemberId,
      Instant seenAt,
      String description,
      double latitude,
      double longitude,
      Instant createdAt,
      long version) {}
}

final class LostFoundSightingNotFoundException extends DomainProblemException {
  LostFoundSightingNotFoundException() {
    super(HttpStatus.NOT_FOUND, "LOST_FOUND_SIGHTING_NOT_FOUND");
  }
}
