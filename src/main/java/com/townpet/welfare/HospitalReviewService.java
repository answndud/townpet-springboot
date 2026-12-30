package com.townpet.welfare;

import com.townpet.common.UuidV7;
import com.townpet.welfare.api.HospitalReviewDirectory;
import java.sql.*;
import java.time.Instant;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class HospitalReviewService implements HospitalReviewDirectory {
  private static final int PUBLIC_LIMIT = 100;
  private final JdbcTemplate jdbc;

  HospitalReviewService(JdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  @Transactional(readOnly = true)
  List<Review> list(String hospital) {
    String clause = hospital == null ? "" : " AND hospital_name ILIKE ?";
    Object[] args = hospital == null ? new Object[] {} : new Object[] {"%" + hospital + "%"};
    return jdbc.query(
        "SELECT id,author_member_id,hospital_name,address,rating,body,created_at,updated_at,version FROM hospital_review WHERE hidden_at IS NULL"
            + clause
            + " ORDER BY created_at DESC,id DESC LIMIT ?",
        (rs, n) -> map(rs),
        appendLimit(args));
  }

  private static Object[] appendLimit(Object[] args) {
    Object[] limited = java.util.Arrays.copyOf(args, args.length + 1);
    limited[args.length] = PUBLIC_LIMIT;
    return limited;
  }

  @Override
  @Transactional(readOnly = true)
  public boolean exists(UUID reviewId) {
    return Boolean.TRUE.equals(
        jdbc.queryForObject(
            "SELECT EXISTS (SELECT 1 FROM hospital_review WHERE id = ? AND hidden_at IS NULL)", Boolean.class, reviewId));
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
    jdbc.update("DELETE FROM hospital_review WHERE id = ?", id);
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
