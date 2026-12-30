package com.townpet.lostfound;

import com.townpet.common.DomainProblemException;
import com.townpet.common.UuidV7;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class LostFoundAlertService {
  private static final Duration CLOCK_DIFFERENCE = Duration.ofMinutes(10);
  private final JdbcTemplate jdbc;
  private final Clock clock;

  LostFoundAlertService(JdbcTemplate jdbc, Clock clock) {
    this.jdbc = jdbc;
    this.clock = clock;
  }

  /** The newest time leads the list, so a future one would hold the top of it. */
  void requirePast(Instant seenAt) {
    if (seenAt.isAfter(Instant.now(clock).plus(CLOCK_DIFFERENCE))) throw new SeenInFutureException();
  }

  @Transactional
  AlertView create(
      UUID reporterMemberId,
      LostFoundAlertKind kind,
      String title,
      String description,
      Instant lastSeenAt,
      double latitude,
      double longitude) {
    requirePast(lastSeenAt);
    UUID id = UuidV7.randomUuid();
    jdbc.update(
        "INSERT INTO lost_found_alert "
            + "(id, reporter_member_id, kind, title, description, last_seen_at, approx_location) "
            + "VALUES (?, ?, ?, ?, ?, ?, ST_SetSRID(ST_MakePoint(?, ?), 4326)::geography)",
        id,
        reporterMemberId,
        kind.name(),
        title.trim(),
        description.trim(),
        Timestamp.from(lastSeenAt),
        approximate(longitude),
        approximate(latitude));
    return find(id).orElseThrow();
  }

  // Public locations are kept on a 0.0025 degree grid (about 250 m); V070 applies the same rounding.
  static double approximate(double degrees) {
    return Math.rint(degrees * 400) / 400;
  }

  @Transactional(readOnly = true)
  Optional<AlertView> find(UUID id) {
    return jdbc
        .query(
            "SELECT id, reporter_member_id, kind, status, title, description, last_seen_at, "
                + "ST_Y(approx_location::geometry) AS latitude, "
                + "ST_X(approx_location::geometry) AS longitude, created_at, updated_at, version, "
                + "resolution_outcome, close_reason "
                + "FROM lost_found_alert WHERE id = ? AND hidden_at IS NULL",
            (rs, rowNum) ->
                new AlertView(
                    rs.getObject("id", UUID.class),
                    rs.getObject("reporter_member_id", UUID.class),
                    LostFoundAlertKind.valueOf(rs.getString("kind")),
                    LostFoundAlertStatus.valueOf(rs.getString("status")),
                    rs.getString("title"),
                    rs.getString("description"),
                    rs.getTimestamp("last_seen_at").toInstant(),
                    rs.getDouble("latitude"),
                    rs.getDouble("longitude"),
                    rs.getTimestamp("created_at").toInstant(),
                    rs.getTimestamp("updated_at").toInstant(),
                    rs.getLong("version"),
                    rs.getString("resolution_outcome"),
                    rs.getString("close_reason")),
            id)
        .stream()
        .findFirst();
  }

  @Transactional(readOnly = true)
  List<AlertView> listActive(
      Optional<LostFoundAlertKind> kind,
      int limit,
      Optional<Double> latitude,
      Optional<Double> longitude,
      Optional<Integer> radiusMeters) {
    String kindClause = kind.isPresent() ? " AND kind = ?" : "";
    String radiusClause =
        radiusMeters.isPresent()
            ? " AND ST_DWithin(approx_location, ST_SetSRID(ST_MakePoint(?, ?), 4326)::geography, ?)"
            : "";
    String sql =
        "SELECT id, reporter_member_id, kind, status, title, description, last_seen_at, "
            + "ST_Y(approx_location::geometry) AS latitude, "
            + "ST_X(approx_location::geometry) AS longitude, created_at, updated_at, version, "
            + "resolution_outcome, close_reason "
            + "FROM lost_found_alert WHERE hidden_at IS NULL AND status = 'ACTIVE'"
            + kindClause
            + radiusClause
            + " ORDER BY last_seen_at DESC, id DESC LIMIT ?";
    java.util.List<Object> values = new java.util.ArrayList<>();
    kind.ifPresent(value -> values.add(value.name()));
    if (radiusMeters.isPresent()) {
      values.add(longitude.orElseThrow());
      values.add(latitude.orElseThrow());
      values.add(radiusMeters.get());
    }
    values.add(limit);
    Object[] args = values.toArray();
    return jdbc.query(sql, (rs, rowNum) -> mapAlert(rs), args);
  }

  /** A null point keeps the place: the exact one was never stored, so the author cannot resend it. */
  @Transactional
  AlertView update(
      UUID ownerMemberId,
      UUID alertId,
      long version,
      String title,
      String description,
      Instant lastSeenAt,
      @Nullable Double latitude,
      @Nullable Double longitude) {
    requirePast(lastSeenAt);
    AlertView current = find(alertId).orElseThrow(LostFoundAlertNotFoundException::new);
    if (!current.reporterMemberId().equals(ownerMemberId)) {
      throw new LostFoundAlertOwnershipException();
    }
    int updated =
        jdbc.update(
            "UPDATE lost_found_alert SET title = ?, description = ?, last_seen_at = ?, "
                + "approx_location = ST_SetSRID(ST_MakePoint(?, ?), 4326)::geography, "
                + "updated_at = CURRENT_TIMESTAMP, version = version + 1 "
                + "WHERE id = ? AND version = ? AND status = 'ACTIVE'",
            title.trim(),
            description.trim(),
            Timestamp.from(lastSeenAt),
            approximate(longitude == null ? current.longitude() : longitude),
            approximate(latitude == null ? current.latitude() : latitude),
            alertId,
            version);
    if (updated != 1) throw new LostFoundAlertStateException();
    return find(alertId).orElseThrow(LostFoundAlertNotFoundException::new);
  }

  @Transactional
  AlertView changeStatus(
      UUID ownerMemberId,
      UUID alertId,
      LostFoundAlertStatus nextStatus,
      String resolutionOutcome,
      String closeReason,
      String reopenReason) {
    AlertView current = find(alertId).orElseThrow(LostFoundAlertNotFoundException::new);
    if (!current.reporterMemberId().equals(ownerMemberId)) {
      throw new LostFoundAlertOwnershipException();
    }
    boolean reopening = nextStatus == LostFoundAlertStatus.ACTIVE;
    if ((!reopening && current.status() != LostFoundAlertStatus.ACTIVE)
        || (reopening && current.status() == LostFoundAlertStatus.ACTIVE)) {
      throw new LostFoundAlertStateException();
    }
    if (nextStatus == LostFoundAlertStatus.RESOLVED
        && (resolutionOutcome == null || resolutionOutcome.isBlank())) {
      throw new LostFoundAlertStateException();
    }
    if (nextStatus == LostFoundAlertStatus.CLOSED
        && (closeReason == null || closeReason.isBlank())) {
      throw new LostFoundAlertStateException();
    }
    if (reopening && (reopenReason == null || reopenReason.isBlank())) {
      throw new LostFoundAlertStateException();
    }
    int updated =
        jdbc.update(
            "UPDATE lost_found_alert SET status = ?, resolution_outcome = ?, close_reason = ?, "
                + "reopen_reason = ?, "
                + "updated_at = CURRENT_TIMESTAMP, version = version + 1 "
                + "WHERE id = ? AND reporter_member_id = ? AND version = ?",
            nextStatus.name(),
            blankToNull(resolutionOutcome),
            blankToNull(closeReason),
            blankToNull(reopenReason),
            alertId,
            ownerMemberId,
            current.version());
    if (updated != 1) throw new LostFoundAlertStateException();
    jdbc.update(
        "INSERT INTO lost_found_alert_status_history "
            + "(id, alert_id, actor_member_id, from_status, to_status, reason) "
            + "VALUES (?, ?, ?, ?, ?, ?)",
        UuidV7.randomUuid(),
        alertId,
        ownerMemberId,
        current.status().name(),
        nextStatus.name(),
        blankToNull(
            reopening
                ? reopenReason
                : (nextStatus == LostFoundAlertStatus.RESOLVED ? resolutionOutcome : closeReason)));
    return find(alertId).orElseThrow(LostFoundAlertNotFoundException::new);
  }

  private static AlertView mapAlert(java.sql.ResultSet rs) throws java.sql.SQLException {
    return new AlertView(
        rs.getObject("id", UUID.class),
        rs.getObject("reporter_member_id", UUID.class),
        LostFoundAlertKind.valueOf(rs.getString("kind")),
        LostFoundAlertStatus.valueOf(rs.getString("status")),
        rs.getString("title"),
        rs.getString("description"),
        rs.getTimestamp("last_seen_at").toInstant(),
        rs.getDouble("latitude"),
        rs.getDouble("longitude"),
        rs.getTimestamp("created_at").toInstant(),
        rs.getTimestamp("updated_at").toInstant(),
        rs.getLong("version"),
        rs.getString("resolution_outcome"),
        rs.getString("close_reason"));
  }

  @Nullable
  private static String blankToNull(@Nullable String value) {
    return value == null || value.isBlank() ? null : value.trim();
  }

  record AlertView(
      UUID id,
      UUID reporterMemberId,
      LostFoundAlertKind kind,
      LostFoundAlertStatus status,
      String title,
      String description,
      Instant lastSeenAt,
      double latitude,
      double longitude,
      Instant createdAt,
      Instant updatedAt,
      long version,
      String resolutionOutcome,
      String closeReason) {}
}

final class LostFoundAlertNotFoundException extends DomainProblemException {
  LostFoundAlertNotFoundException() {
    super(HttpStatus.NOT_FOUND, "LOST_FOUND_ALERT_NOT_FOUND");
  }
}

final class LostFoundAlertOwnershipException extends DomainProblemException {
  LostFoundAlertOwnershipException() {
    super(HttpStatus.FORBIDDEN, "LOST_FOUND_ALERT_OWNERSHIP");
  }
}

final class SeenInFutureException extends DomainProblemException {
  SeenInFutureException() {
    super(HttpStatus.BAD_REQUEST, "SEEN_IN_FUTURE");
  }
}

final class LostFoundAlertStateException extends DomainProblemException {
  LostFoundAlertStateException() {
    super(HttpStatus.CONFLICT, "LOST_FOUND_ALERT_STATE");
  }
}
