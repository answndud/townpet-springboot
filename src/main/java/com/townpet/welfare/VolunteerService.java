package com.townpet.welfare;

import com.townpet.common.CapacityTakenException;
import com.townpet.common.ItemPage;
import com.townpet.common.ListFilter;
import com.townpet.common.PageCursor;
import com.townpet.common.UuidV7;
import com.townpet.member.api.ExampleMembers;
import com.townpet.notification.api.NotificationEvent;
import com.townpet.relationship.api.BlockDirectory;
import java.sql.*;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.*;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
class VolunteerService {
  private final Clock clock;
  private final JdbcTemplate jdbc;
  private final ApplicationEventPublisher events;
  private final ExampleMembers examples;
  private final BlockDirectory blocks;

  VolunteerService(
      JdbcTemplate jdbc, ApplicationEventPublisher events, Clock clock, ExampleMembers examples,
      BlockDirectory blocks) {
    this.blocks = blocks;
    this.jdbc = jdbc;
    this.events = events;
    this.clock = clock;
    this.examples = examples;
  }

  @Transactional(readOnly = true)
  ItemPage<Opportunity> list(Set<UUID> blocked, @Nullable String cursor, int limit) {
    PageCursor.requireLimit(limit, 100);
    ListFilter filter =
        new ListFilter(
                "hidden_at IS NULL AND status IN ('OPEN','FULL') AND starts_at > CURRENT_TIMESTAMP")
            .without("publisher_member_id", blocked);
    String sql =
        "SELECT id,publisher_member_id,title,description,organization,location,starts_at,capacity,status,created_at,updated_at,version FROM volunteer_opportunity"
            + filter.soonestFirst("starts_at", cursor, limit);
    return ItemPage.of(
        jdbc.query(sql, (rs, n) -> map(rs), filter.values()),
        limit,
        item -> new PageCursor(item.startsAt(), item.id()));
  }

  @Transactional(readOnly = true)
  Optional<Opportunity> find(UUID id) {
    return jdbc
        .query(
            "SELECT id,publisher_member_id,title,description,organization,location,starts_at,capacity,status,created_at,updated_at,version FROM volunteer_opportunity WHERE id=? AND hidden_at IS NULL",
            (rs, n) -> map(rs),
            id)
        .stream()
        .findFirst();
  }

  @Transactional
  Opportunity create(
      UUID publisher,
      String title,
      String description,
      String organization,
      String location,
      Instant startsAt,
      int capacity) {
    requireFuture(startsAt);
    UUID id = UuidV7.randomUuid();
    jdbc.update(
        "INSERT INTO volunteer_opportunity(id,publisher_member_id,title,description,organization,location,starts_at,capacity) VALUES(?,?,?,?,?,?,?,?)",
        id,
        publisher,
        title.trim(),
        description.trim(),
        organization.trim(),
        location.trim(),
        Timestamp.from(startsAt),
        capacity);
    return find(id).orElseThrow();
  }

  @Transactional
  Opportunity update(
      UUID member,
      UUID id,
      long version,
      String title,
      String description,
      String organization,
      String location,
      Instant startsAt,
      int capacity) {
    Opportunity current = lockOwned(member, id, version);
    requireFuture(startsAt);
    List<UUID> applicants = applicants(id);
    int accepted = accepted(id);
    if (accepted > capacity) throw new CapacityTakenException(accepted);
    jdbc.update(
        "UPDATE volunteer_opportunity SET title=?,description=?,organization=?,location=?,starts_at=?,capacity=?,status=?,updated_at=CURRENT_TIMESTAMP,version=version+1 WHERE id=?",
        title.trim(),
        description.trim(),
        organization.trim(),
        location.trim(),
        Timestamp.from(startsAt),
        capacity,
        accepted >= capacity ? "FULL" : "OPEN",
        id);
    if (!current.startsAt().equals(startsAt) || !current.location().equals(location.trim())) {
      notifyAll(applicants, member, id, "봉사 일시나 장소가 바뀌었습니다", "신청한 봉사의 바뀐 내용을 확인해 주세요.");
    }
    return find(id).orElseThrow();
  }

  @Transactional
  Opportunity close(UUID member, UUID id, long version) {
    lockOwned(member, id, version);
    jdbc.update(
        "UPDATE volunteer_opportunity SET status='CLOSED',updated_at=CURRENT_TIMESTAMP,version=version+1 WHERE id=?",
        id);
    for (UUID applicant : applicants(id)) events.publishEvent(closed(applicant, member, id));
    return find(id).orElseThrow();
  }

  private void requireFuture(Instant startsAt) {
    if (!startsAt.isAfter(Instant.now(clock))) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "startsAt must be in the future");
    }
  }

  static NotificationEvent closed(UUID applicant, UUID publisher, UUID opportunity) {
    return notification(applicant, publisher, opportunity, "봉사 모집이 취소되었습니다", "신청한 봉사의 모집이 취소되었습니다.");
  }

  private static NotificationEvent notification(
      UUID recipient, UUID actor, UUID opportunity, String title, String body) {
    return new NotificationEvent(
        recipient, UuidV7.randomUuid(), actor, "VOLUNTEER", title, body, "/volunteer/" + opportunity);
  }

  private Opportunity lock(UUID id) {
    return jdbc
        .query(
            "SELECT id,publisher_member_id,title,description,organization,location,starts_at,capacity,status,created_at,updated_at,version "
                + "FROM volunteer_opportunity WHERE id = ? AND hidden_at IS NULL FOR UPDATE",
            (rs, row) -> map(rs),
            id)
        .stream()
        .findFirst()
        .orElseThrow(VolunteerNotFoundException::new);
  }

  private Opportunity lockOwned(UUID member, UUID id, long version) {
    Opportunity opportunity = lock(id);
    if (!opportunity.publisherMemberId().equals(member)) throw new WelfareOwnershipException();
    if (opportunity.version() != version
        || opportunity.status().equals("CLOSED")
        || !opportunity.startsAt().isAfter(Instant.now(clock))) {
      throw new WelfareEditConflictException();
    }
    return opportunity;
  }

  private List<UUID> applicants(UUID id) {
    return jdbc.queryForList(
        "SELECT applicant_member_id FROM volunteer_application WHERE opportunity_id = ? AND status IN ('PENDING', 'ACCEPTED')",
        UUID.class,
        id);
  }

  private void notifyAll(
      List<UUID> recipients, UUID actor, UUID opportunity, String title, String body) {
    for (UUID recipient : recipients) {
      events.publishEvent(notification(recipient, actor, opportunity, title, body));
    }
  }

  @Transactional
  void apply(UUID applicant, UUID id, String message) {
    Opportunity opportunity = lock(id);
    if (blocks.isBlocked(applicant, opportunity.publisherMemberId())) {
      throw new VolunteerNotFoundException();
    }
    examples.requireReal(opportunity.publisherMemberId());
    if (!Set.of("OPEN", "FULL").contains(opportunity.status())) {
      throw new VolunteerStateException("Opportunity is closed");
    }
    if (!opportunity.startsAt().isAfter(Instant.now(clock))) {
      throw new VolunteerStateException("Opportunity has already started");
    }
    if (accepted(id) >= opportunity.capacity()) {
      throw new VolunteerStateException("Opportunity is full");
    }
    // Whoever took an application back may apply again.
    int applied =
        jdbc.update(
            "INSERT INTO volunteer_application AS a (id,opportunity_id,applicant_member_id,message) VALUES(?,?,?,?)"
                + " ON CONFLICT (opportunity_id, applicant_member_id) DO UPDATE"
                + " SET status = 'PENDING', message = EXCLUDED.message, created_at = CURRENT_TIMESTAMP"
                + " WHERE a.status = 'WITHDRAWN'",
            UuidV7.randomUuid(),
            id,
            applicant,
            message.trim());
    if (applied != 1) throw new VolunteerStateException("Already applied");
    events.publishEvent(
        notification(
            opportunity.publisherMemberId(),
            applicant,
            id,
            "새 봉사 신청이 있습니다",
            "등록한 봉사 기회에 새로운 신청이 있습니다."));
  }

  @Transactional(readOnly = true)
  Optional<Application> ownApplication(UUID applicant, UUID id) {
    if (find(id).isEmpty()) throw new VolunteerNotFoundException();
    return jdbc
        .query(
            "SELECT id,applicant_member_id,message,status,created_at FROM volunteer_application WHERE opportunity_id=? AND applicant_member_id=?",
            (rs, row) -> application(rs),
            id,
            applicant)
        .stream()
        .findFirst();
  }

  /** Also after the publisher has accepted, as long as it has not started. */
  @Transactional
  void withdraw(UUID applicant, UUID id) {
    Opportunity opportunity = lock(id);
    boolean accepted =
        ownApplication(applicant, id)
            .filter(application -> application.status().equals("ACCEPTED"))
            .isPresent();
    if (accepted && !opportunity.startsAt().isAfter(Instant.now(clock))) {
      throw new VolunteerStateException("Opportunity has already started");
    }
    int updated =
        jdbc.update(
            "UPDATE volunteer_application SET status='WITHDRAWN' WHERE opportunity_id=? AND applicant_member_id=? AND status IN ('PENDING','ACCEPTED')",
            id,
            applicant);
    if (updated != 1) throw new VolunteerStateException("No application to take back");
    countPlaces(id);
    if (accepted && !opportunity.status().equals("CLOSED")) {
      notifyAll(
          List.of(opportunity.publisherMemberId()),
          applicant,
          id,
          "수락한 봉사자가 신청을 취소했습니다",
          "등록한 봉사 \"" + opportunity.title() + "\"에 빈자리가 생겼습니다.");
    }
  }

  private int accepted(UUID id) {
    Integer count =
        jdbc.queryForObject(
            "SELECT COUNT(*) FROM volunteer_application WHERE opportunity_id = ? AND status = 'ACCEPTED'",
            Integer.class,
            id);
    return Objects.requireNonNullElse(count, 0);
  }

  /** Full once every place is taken by someone accepted, open again when one is given back. */
  private void countPlaces(UUID id) {
    int accepted = accepted(id);
    jdbc.update(
        "UPDATE volunteer_opportunity SET status = CASE WHEN capacity <= ? THEN 'FULL' ELSE 'OPEN' END,"
            + " updated_at = CURRENT_TIMESTAMP WHERE id = ? AND status IN ('OPEN', 'FULL')",
        accepted,
        id);
  }

  /** Only the publisher sees who applied and what they wrote. */
  @Transactional(readOnly = true)
  List<Application> applications(UUID member, UUID id) {
    Opportunity opportunity = find(id).orElseThrow(VolunteerNotFoundException::new);
    if (!opportunity.publisherMemberId().equals(member)) throw new WelfareOwnershipException();
    return jdbc.query(
        "SELECT id,applicant_member_id,message,status,created_at FROM volunteer_application WHERE opportunity_id=? ORDER BY created_at,id",
        (rs, row) -> application(rs),
        id);
  }

  /** Declining also takes an acceptance back, until the activity starts. */
  @Transactional
  Application decide(UUID member, UUID id, UUID applicationId, String status) {
    Opportunity opportunity = lock(id);
    if (!opportunity.publisherMemberId().equals(member)) throw new WelfareOwnershipException();
    boolean accepted = status.equals("ACCEPTED");
    if (accepted) requireAcceptable(opportunity, applicationId);
    boolean takenBack =
        !accepted
            && opportunity.startsAt().isAfter(Instant.now(clock))
            && jdbc.update(
                    "UPDATE volunteer_application SET status='PENDING' WHERE id=? AND opportunity_id=? AND status='ACCEPTED'",
                    applicationId,
                    id)
                == 1;
    int updated =
        jdbc.update(
            "UPDATE volunteer_application SET status=? WHERE id=? AND opportunity_id=? AND status='PENDING'",
            status,
            applicationId,
            id);
    if (updated != 1) throw new WelfareEditConflictException();
    countPlaces(id);
    Application application =
        jdbc.query(
                "SELECT id,applicant_member_id,message,status,created_at FROM volunteer_application WHERE id=?",
                (rs, row) -> application(rs),
                applicationId)
            .getFirst();
    notifyAll(
        List.of(application.applicantMemberId()),
        member,
        id,
        accepted ? "봉사 신청이 수락되었습니다" : takenBack ? "봉사 수락이 취소되었습니다" : "봉사 신청이 거절되었습니다",
        "신청한 봉사 \"" + opportunity.title() + "\"의 결과입니다.");
    return application;
  }

  /** Either may have changed since the application. */
  private void requireAcceptable(Opportunity opportunity, UUID applicationId) {
    for (UUID applicant :
        jdbc.queryForList(
            "SELECT applicant_member_id FROM volunteer_application WHERE id=? AND opportunity_id=?",
            UUID.class,
            applicationId,
            opportunity.id())) {
      if (blocks.isBlocked(opportunity.publisherMemberId(), applicant)) {
        throw new VolunteerNotFoundException();
      }
    }
    if (!opportunity.startsAt().isAfter(Instant.now(clock))) {
      throw new VolunteerStateException("Opportunity has already started");
    }
    if (accepted(opportunity.id()) >= opportunity.capacity()) {
      throw new VolunteerStateException("Opportunity is full");
    }
  }

  private static Application application(ResultSet r) throws SQLException {
    return new Application(
        r.getObject("id", UUID.class),
        r.getObject("applicant_member_id", UUID.class),
        r.getString("message"),
        r.getString("status"),
        r.getTimestamp("created_at").toInstant());
  }

  private static Opportunity map(ResultSet r) throws SQLException {
    return new Opportunity(
        r.getObject("id", UUID.class),
        r.getObject("publisher_member_id", UUID.class),
        r.getString("title"),
        r.getString("description"),
        r.getString("organization"),
        r.getString("location"),
        r.getTimestamp("starts_at").toInstant(),
        r.getInt("capacity"),
        r.getString("status"),
        r.getTimestamp("created_at").toInstant(),
        r.getTimestamp("updated_at").toInstant(),
        r.getLong("version"));
  }

  record Application(
      UUID id, UUID applicantMemberId, String message, String status, Instant createdAt) {}

  record Opportunity(
      UUID id,
      UUID publisherMemberId,
      String title,
      String description,
      String organization,
      String location,
      Instant startsAt,
      int capacity,
      String status,
      Instant createdAt,
      Instant updatedAt,
      long version) {}
}
