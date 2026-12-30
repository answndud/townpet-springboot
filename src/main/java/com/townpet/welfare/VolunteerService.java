package com.townpet.welfare;

import com.townpet.common.UuidV7;
import com.townpet.notification.api.NotificationEvent;
import java.sql.*;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.*;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class VolunteerService {
  private static final int PUBLIC_LIMIT = 100;
  private final Clock clock;
  private final JdbcTemplate jdbc;
  private final ApplicationEventPublisher events;

  VolunteerService(JdbcTemplate jdbc, ApplicationEventPublisher events, Clock clock) {
    this.jdbc = jdbc;
    this.events = events;
    this.clock = clock;
  }

  @Transactional(readOnly = true)
  List<Opportunity> list() {
    return jdbc.query(
        "SELECT id,publisher_member_id,title,description,organization,location,starts_at,capacity,status,created_at,updated_at,version FROM volunteer_opportunity WHERE hidden_at IS NULL AND status IN ('OPEN','FULL') AND starts_at > CURRENT_TIMESTAMP ORDER BY starts_at,id LIMIT ?",
        (rs, n) -> map(rs),
        PUBLIC_LIMIT);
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
  void apply(UUID applicant, UUID id, String message) {
    Opportunity opportunity =
        jdbc
            .query(
                "SELECT id,publisher_member_id,title,description,organization,location,starts_at,capacity,status,created_at,updated_at,version "
                    + "FROM volunteer_opportunity WHERE id = ? AND hidden_at IS NULL FOR UPDATE",
                (rs, row) -> map(rs),
                id)
            .stream()
            .findFirst()
            .orElseThrow(VolunteerNotFoundException::new);
    if (!Set.of("OPEN", "FULL").contains(opportunity.status())) {
      throw new VolunteerStateException("Opportunity is closed");
    }
    if (!opportunity.startsAt().isAfter(Instant.now(clock))) {
      throw new VolunteerStateException("Opportunity has already started");
    }
    Integer applicationCountValue =
        jdbc.queryForObject(
            "SELECT COUNT(*) FROM volunteer_application WHERE opportunity_id = ?",
            Integer.class,
            id);
    int applicationCount = Objects.requireNonNullElse(applicationCountValue, 0);
    if (applicationCount >= opportunity.capacity()) {
      jdbc.update(
          "UPDATE volunteer_opportunity SET status = 'FULL', updated_at = CURRENT_TIMESTAMP WHERE id = ?",
          id);
      throw new VolunteerStateException("Opportunity is full");
    }
    try {
      jdbc.update(
          "INSERT INTO volunteer_application(id,opportunity_id,applicant_member_id,message) VALUES(?,?,?,?)",
          UuidV7.randomUuid(),
          id,
          applicant,
          message.trim());
      if (applicationCount + 1 >= opportunity.capacity()) {
        jdbc.update(
            "UPDATE volunteer_opportunity SET status = 'FULL', updated_at = CURRENT_TIMESTAMP WHERE id = ?",
            id);
      }
    } catch (org.springframework.dao.DataIntegrityViolationException e) {
      throw new VolunteerStateException("Already applied");
    }
    events.publishEvent(
        new NotificationEvent(
            opportunity.publisherMemberId(),
            UuidV7.randomUuid(),
            applicant,
            "VOLUNTEER",
            "새 봉사 신청이 있습니다",
            "등록한 봉사 기회에 새로운 신청이 있습니다.",
            "/volunteer"));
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
