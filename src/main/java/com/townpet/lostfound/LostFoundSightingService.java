package com.townpet.lostfound;

import com.townpet.catalog.api.Neighborhoods;
import com.townpet.common.DomainProblemException;
import com.townpet.common.RequestRateLimiter;
import com.townpet.common.UuidV7;
import com.townpet.member.api.ExampleMembers;
import com.townpet.notification.api.NotificationEvent;
import com.townpet.relationship.api.BlockDirectory;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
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
             ST_X(s.approx_location::geometry) AS longitude, s.neighborhood_id, s.created_at, s.version,
             a.reporter_member_id AS alert_owner,
             a.status = 'ACTIVE' AND s.exact_location IS NOT NULL AS exact
      FROM lost_found_sighting_report s JOIN lost_found_alert a ON a.id = s.alert_id
      WHERE a.hidden_at IS NULL AND s.hidden_at IS NULL AND s.deleted_at IS NULL
      """;

  /** From one member about one post. */
  private static final int MAX_PER_DAY = 5;

  private final JdbcTemplate jdbc;
  private final RequestRateLimiter limiter;
  private final LostFoundAlertService alerts;
  private final ApplicationEventPublisher events;
  private final ExampleMembers examples;
  private final BlockDirectory blocks;
  private final Clock clock;
  private final Neighborhoods neighborhoods;

  LostFoundSightingService(
      JdbcTemplate jdbc,
      LostFoundAlertService alerts,
      ApplicationEventPublisher events,
      ExampleMembers examples,
      Clock clock,
      BlockDirectory blocks,
      Neighborhoods neighborhoods,
      RequestRateLimiter limiter) {
    this.limiter = limiter;
    this.neighborhoods = neighborhoods;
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
      Place place,
      Double exactLatitude,
      Double exactLongitude) {
    if ((exactLatitude == null) != (exactLongitude == null)) {
      throw new IllegalArgumentException("Exact latitude and longitude must be provided together");
    }
    alerts.requirePast(seenAt);
    place.require();
    neighborhoods.requireKnown(place.neighborhoodId());
    LostFoundAlertService.AlertView alert =
        alerts.find(alertId).orElseThrow(LostFoundAlertNotFoundException::new);
    if (blocks.isBlocked(reporterMemberId, alert.reporterMemberId())) {
      throw new LostFoundAlertNotFoundException();
    }
    examples.requireReal(alert.reporterMemberId());
    if (alert.status() != LostFoundAlertStatus.ACTIVE) {
      throw new LostFoundAlertStateException();
    }
    // Each one may send the author a mail, and the site can send few a day.
    if (!limiter.acquire(
        "sighting-alert", reporterMemberId + "|" + alertId, MAX_PER_DAY, Duration.ofDays(1))) {
      throw new LostFoundSightingLimitException();
    }
    UUID id = UuidV7.randomUuid();
    jdbc.update(
        "INSERT INTO lost_found_sighting_report "
            + "(id, alert_id, reporter_member_id, seen_at, description, neighborhood_id, "
            + "approx_location, exact_location, visibility) "
            + "VALUES (?, ?, ?, ?, ?, ?, ST_SetSRID(ST_MakePoint(?, ?), 4326)::geography, "
            // ST_MakePoint is null for null input and, unlike "? IS NULL", gives the parameters a type.
            + "ST_SetSRID(ST_MakePoint(?, ?), 4326)::geography, ?)",
        id,
        alertId,
        reporterMemberId,
        Timestamp.from(seenAt),
        description.trim(),
        place.neighborhoodId(),
        place.publicLongitude(),
        place.publicLatitude(),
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

  /** An empty place keeps the stored one, the exact one included. */
  @Transactional
  SightingView update(
      UUID memberId,
      UUID id,
      long version,
      Instant seenAt,
      String description,
      Place place) {
    alerts.requirePast(seenAt);
    neighborhoods.requireKnown(place.neighborhoodId());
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
    if (!place.isEmpty()) {
      jdbc.update(
          "UPDATE lost_found_sighting_report SET"
              + " neighborhood_id = ?, approx_location = ST_SetSRID(ST_MakePoint(?, ?), 4326)::geography,"
              + " exact_location = NULL, visibility = 'PUBLIC_APPROXIMATE' WHERE id = ?",
          place.neighborhoodId(),
          place.publicLongitude(),
          place.publicLatitude(),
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
        new Place(
            row.getObject("neighborhood_id", UUID.class),
            row.getObject("latitude", Double.class),
            row.getObject("longitude", Double.class)),
        row.getTimestamp("created_at").toInstant(),
        row.getLong("version"),
        row.getObject("alert_owner", UUID.class),
        row.getBoolean("exact"));
  }

  record SightingView(
      UUID id,
      UUID alertId,
      UUID reporterMemberId,
      Instant seenAt,
      String description,
      Place place,
      Instant createdAt,
      long version,
      UUID alertOwnerId,
      boolean exact) {
    /** Whether the exact place can be opened; nobody but the author of the post learns of it. */
    boolean exactFor(@Nullable UUID viewer) {
      return exact && alertOwnerId.equals(viewer);
    }
  }
}

final class LostFoundSightingLimitException extends DomainProblemException {
  LostFoundSightingLimitException() {
    super(HttpStatus.TOO_MANY_REQUESTS, "SIGHTING_LIMIT");
  }
}

final class LostFoundSightingNotFoundException extends DomainProblemException {
  LostFoundSightingNotFoundException() {
    super(HttpStatus.NOT_FOUND, "LOST_FOUND_SIGHTING_NOT_FOUND");
  }
}
