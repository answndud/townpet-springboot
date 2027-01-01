package com.townpet.welfare;

import com.townpet.common.ItemPage;
import com.townpet.common.LikePattern;
import com.townpet.common.ListFilter;
import com.townpet.common.PageCursor;
import com.townpet.common.UuidV7;
import java.sql.*;
import java.time.Instant;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class HospitalReviewService {
  private final JdbcTemplate jdbc;

  HospitalReviewService(JdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  @Transactional(readOnly = true)
  ItemPage<Review> list(
      @Nullable String hospital, Set<UUID> blocked, @Nullable String cursor, int limit) {
    PageCursor.requireLimit(limit, 100);
    ListFilter filter = new ListFilter("hidden_at IS NULL").without("author_member_id", blocked);
    if (hospital != null) filter.and("hospital_name ILIKE ?", LikePattern.containing(hospital));
    String sql =
        "SELECT id,author_member_id,hospital_name,address,rating,body,created_at,updated_at,version FROM hospital_review"
            + filter.newestFirst("created_at", cursor, limit);
    return ItemPage.of(
        jdbc.query(sql, (rs, n) -> map(rs), filter.values()),
        limit,
        item -> new PageCursor(item.createdAt(), item.id()));
  }

  @Transactional(readOnly = true)
  Optional<Review> find(UUID id) {
    return jdbc
        .query(
            "SELECT id,author_member_id,hospital_name,address,rating,body,created_at,updated_at,version FROM hospital_review WHERE id=? AND hidden_at IS NULL",
            (rs, n) -> map(rs),
            id)
        .stream()
        .findFirst();
  }

  @Transactional
  Review create(UUID author, String name, String address, int rating, String body) {
    UUID id = UuidV7.randomUuid();
    try {
      jdbc.update(
          "INSERT INTO hospital_review(id,author_member_id,hospital_name,address,rating,body) VALUES(?,?,?,?,?,?)",
          id,
          author,
          name.trim(),
          address.trim(),
          rating,
          body.trim());
    } catch (org.springframework.dao.DataIntegrityViolationException e) {
      throw new HospitalReviewAlreadyExistsException();
    }
    return find(id).orElseThrow();
  }

  @Transactional
  Review update(
      UUID member, UUID id, long version, String name, String address, int rating, String body) {
    requireOwned(member, id);
    int updated;
    try {
      updated =
          jdbc.update(
              "UPDATE hospital_review SET hospital_name=?,address=?,rating=?,body=?,updated_at=CURRENT_TIMESTAMP,version=version+1 WHERE id=? AND version=?",
              name.trim(),
              address.trim(),
              rating,
              body.trim(),
              id,
              version);
    } catch (org.springframework.dao.DataIntegrityViolationException e) {
      throw new HospitalReviewAlreadyExistsException();
    }
    if (updated != 1) throw new WelfareEditConflictException();
    return find(id).orElseThrow();
  }

  @Transactional
  void delete(UUID member, UUID id) {
    requireOwned(member, id);
    jdbc.update(
        "UPDATE hospital_review SET hidden_at = CURRENT_TIMESTAMP, deleted_at = CURRENT_TIMESTAMP,"
            + " version = version + 1 WHERE id = ? AND hidden_at IS NULL",
        id);
  }

  private void requireOwned(UUID member, UUID id) {
    Review review = find(id).orElseThrow(WelfarePostNotFoundException::new);
    if (!review.authorMemberId().equals(member)) throw new WelfareOwnershipException();
  }

  private static Review map(ResultSet r) throws SQLException {
    return new Review(
        r.getObject("id", UUID.class),
        r.getObject("author_member_id", UUID.class),
        r.getString("hospital_name"),
        r.getString("address"),
        r.getInt("rating"),
        r.getString("body"),
        r.getTimestamp("created_at").toInstant(),
        r.getTimestamp("updated_at").toInstant(),
        r.getLong("version"));
  }

  record Review(
      UUID id,
      UUID authorMemberId,
      String hospitalName,
      String address,
      int rating,
      String body,
      Instant createdAt,
      Instant updatedAt,
      long version) {}
}
