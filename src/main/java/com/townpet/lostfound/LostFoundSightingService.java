package com.townpet.lostfound;

import com.townpet.common.UuidV7;
import com.townpet.member.api.ExampleMembers;
import com.townpet.notification.api.NotificationEvent;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class LostFoundSightingService {
  private final JdbcTemplate jdbc;
  private final LostFoundAlertService alerts;
  private final ApplicationEventPublisher events;
  private final ExampleMembers examples;

  LostFoundSightingService(
      JdbcTemplate jdbc,
      LostFoundAlertService alerts,
      ApplicationEventPublisher events,
      ExampleMembers examples) {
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

  @Transactional(readOnly = true)
  Optional<SightingView> find(UUID id) {
    return jdbc
        .query(
            "SELECT id, alert_id, reporter_member_id, seen_at, description, "
                + "ST_Y(approx_location::geometry) AS latitude, "
                + "ST_X(approx_location::geometry) AS longitude, created_at "
                + "FROM lost_found_sighting_report s WHERE id = ? AND EXISTS (SELECT 1"
                + " FROM lost_found_alert a WHERE a.id = s.alert_id AND a.hidden_at IS NULL)",
            (rs, rowNum) ->
                new SightingView(
                    rs.getObject("id", UUID.class),
                    rs.getObject("alert_id", UUID.class),
                    rs.getObject("reporter_member_id", UUID.class),
                    rs.getTimestamp("seen_at").toInstant(),
                    rs.getString("description"),
                    rs.getDouble("latitude"),
                    rs.getDouble("longitude"),
                    rs.getTimestamp("created_at").toInstant()),
            id)
        .stream()
        .findFirst();
  }

  @Transactional(readOnly = true)
  List<SightingView> listForAlert(UUID alertId, int limit) {
    if (alerts.find(alertId).isEmpty()) {
      throw new LostFoundAlertNotFoundException();
    }
    return jdbc.query(
        "SELECT id, alert_id, reporter_member_id, seen_at, description, "
            + "ST_Y(approx_location::geometry) AS latitude, "
            + "ST_X(approx_location::geometry) AS longitude, created_at "
            + "FROM lost_found_sighting_report WHERE alert_id = ? "
            + "ORDER BY seen_at DESC, id DESC LIMIT ?",
        (rs, rowNum) ->
            new SightingView(
                rs.getObject("id", UUID.class),
                rs.getObject("alert_id", UUID.class),
                rs.getObject("reporter_member_id", UUID.class),
                rs.getTimestamp("seen_at").toInstant(),
                rs.getString("description"),
                rs.getDouble("latitude"),
                rs.getDouble("longitude"),
                rs.getTimestamp("created_at").toInstant()),
        alertId,
        limit);
  }

  record SightingView(
      UUID id,
      UUID alertId,
      UUID reporterMemberId,
      Instant seenAt,
      String description,
      double latitude,
      double longitude,
      Instant createdAt) {}
}
