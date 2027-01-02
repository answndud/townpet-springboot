package com.townpet.lostfound;

import com.townpet.catalog.api.Neighborhoods;
import com.townpet.common.DomainProblemException;
import com.townpet.common.ItemPage;
import com.townpet.common.ListFilter;
import com.townpet.common.PageCursor;
import com.townpet.common.UuidV7;
import com.townpet.engagement.api.ContactPartners;
import com.townpet.relationship.api.ContactAgreement.Kind;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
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
  private final Neighborhoods neighborhoods;

  private final ContactPartners contacts;

  LostFoundAlertService(
      JdbcTemplate jdbc, Clock clock, Neighborhoods neighborhoods, ContactPartners contacts) {
    this.contacts = contacts;
    this.neighborhoods = neighborhoods;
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
      @Nullable AnimalKind animalKind,
      String title,
      String description,
      Instant lastSeenAt,
      Place place) {
    requirePast(lastSeenAt);
    place.require();
    neighborhoods.requireKnown(place.neighborhoodId());
    UUID id = UuidV7.randomUuid();
    jdbc.update(
        "INSERT INTO lost_found_alert "
            + "(id, reporter_member_id, kind, animal_kind, title, description, last_seen_at, neighborhood_id, "
            + "approx_location) VALUES (?, ?, ?, ?, ?, ?, ?, ?, "
            // ST_MakePoint is null for null input.
            + "ST_SetSRID(ST_MakePoint(?, ?), 4326)::geography)",
        id,
        reporterMemberId,
        kind.name(),
        (animalKind == null ? AnimalKind.OTHER : animalKind).name(),
        title.trim(),
        description.trim(),
        Timestamp.from(lastSeenAt),
        place.neighborhoodId(),
        place.publicLongitude(),
        place.publicLatitude());
    return find(id).orElseThrow();
  }

  @Transactional(readOnly = true)
  Optional<AlertView> find(UUID id) {
    return jdbc
        .query(
            "SELECT id, reporter_member_id, kind, animal_kind, status, title, description, last_seen_at, "
                + "ST_Y(approx_location::geometry) AS latitude, "
                + "ST_X(approx_location::geometry) AS longitude, neighborhood_id, created_at, updated_at, version, "
                + "resolution_outcome, close_reason "
                + "FROM lost_found_alert WHERE id = ? AND hidden_at IS NULL",
            (rs, rowNum) -> mapAlert(rs),
            id)
        .stream()
        .findFirst();
  }

  /** Limits the list to alerts near a point, or in one of the neighborhoods around it. */
  record Area(
      Set<UUID> neighborhoods,
      @Nullable Double latitude,
      @Nullable Double longitude,
      int radiusMeters) {}

  @Transactional(readOnly = true)
  ItemPage<AlertView> listActive(
      @Nullable LostFoundAlertKind kind,
      @Nullable AnimalKind animalKind,
      String query,
      @Nullable Area area,
      Set<UUID> blocked,
      @Nullable String cursor,
      int limit) {
    PageCursor.requireLimit(limit, 50);
    ListFilter filter =
        new ListFilter("hidden_at IS NULL AND status = 'ACTIVE'")
            .without("reporter_member_id", blocked);
    if (kind != null) filter.and("kind = ?", kind.name());
    if (animalKind != null)
      filter.and(
          "animal_kind = ANY (CAST(? AS varchar[]))",
          animalKind.including().stream().map(Enum::name).collect(Collectors.joining(",", "{", "}")));
    if (!query.isBlank())
      filter.and("position(lower(?) in lower(title || ' ' || description)) > 0", query);
    if (area != null)
      near(filter, area);
    String sql =
        "SELECT id, reporter_member_id, kind, animal_kind, status, title, description, last_seen_at, "
            + "ST_Y(approx_location::geometry) AS latitude, "
            + "ST_X(approx_location::geometry) AS longitude, neighborhood_id, created_at, updated_at, version, "
            + "resolution_outcome, close_reason FROM lost_found_alert"
            + filter.newestFirst("last_seen_at", cursor, limit);
    return ItemPage.of(
        jdbc.query(sql, (rs, rowNum) -> mapAlert(rs), filter.values()),
        limit,
        item -> new PageCursor(item.lastSeenAt(), item.id()));
  }

  private static void near(ListFilter filter, Area area) {
    // Only an alert without a point is judged by its neighborhood, whose middle may be far from it.
    String inNeighborhood =
        "(approx_location IS NULL AND neighborhood_id = ANY (CAST(? AS uuid[])))";
    String ids =
        area.neighborhoods().stream()
            .map(UUID::toString)
            .collect(Collectors.joining(",", "{", "}"));
    Double latitude = area.latitude();
    Double longitude = area.longitude();
    if (latitude == null || longitude == null) {
      filter.and(inNeighborhood, ids);
      return;
    }
    filter.and(
        "("
            + inNeighborhood
            + " OR ST_DWithin(approx_location, ST_SetSRID(ST_MakePoint(?, ?), 4326)::geography, ?))",
        ids,
        longitude,
        latitude,
        area.radiusMeters());
  }

  /** An empty place and a null animal kind keep what was stored. */
  @Transactional
  AlertView update(
      UUID ownerMemberId,
      UUID alertId,
      long version,
      @Nullable AnimalKind animalKind,
      String title,
      String description,
      Instant lastSeenAt,
      Place chosen) {
    requirePast(lastSeenAt);
    neighborhoods.requireKnown(chosen.neighborhoodId());
    AlertView current = find(alertId).orElseThrow(LostFoundAlertNotFoundException::new);
    if (!current.reporterMemberId().equals(ownerMemberId)) {
      throw new LostFoundAlertOwnershipException();
    }
    Place place = chosen.isEmpty() ? current.place() : chosen;
    int updated =
        jdbc.update(
            "UPDATE lost_found_alert SET animal_kind = ?, title = ?, description = ?, last_seen_at = ?, "
                + "neighborhood_id = ?, approx_location = ST_SetSRID(ST_MakePoint(?, ?), 4326)::geography, "
                + "updated_at = CURRENT_TIMESTAMP, version = version + 1 "
                + "WHERE id = ? AND version = ? AND status = 'ACTIVE'",
            (animalKind == null ? current.animalKind() : animalKind).name(),
            title.trim(),
            description.trim(),
            Timestamp.from(lastSeenAt),
            place.neighborhoodId(),
            place.publicLongitude(),
            place.publicLatitude(),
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
    contacts.end(ownerMemberId, Kind.LOST_FOUND, alertId);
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
        AnimalKind.valueOf(rs.getString("animal_kind")),
        LostFoundAlertStatus.valueOf(rs.getString("status")),
        rs.getString("title"),
        rs.getString("description"),
        rs.getTimestamp("last_seen_at").toInstant(),
        new Place(
            rs.getObject("neighborhood_id", UUID.class),
            rs.getObject("latitude", Double.class),
            rs.getObject("longitude", Double.class)),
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
      AnimalKind animalKind,
      LostFoundAlertStatus status,
      String title,
      String description,
      Instant lastSeenAt,
      Place place,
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
