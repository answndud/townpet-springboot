package com.townpet.member.api;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Creates member accounts for sign-up. Call it inside the transaction that adds the credential. */
@Component
public class MemberRegistration {
  /** Any fixed number works, as long as nothing else locks on it. */
  private static final long SIGN_UP_LOCK = 7_301_944_120_250L;

  private final JdbcTemplate jdbc;

  MemberRegistration(JdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  /**
   * Makes sign-ups wait for each other until the transaction ends. Older accounts may share a
   * nickname, so no unique index can keep two simultaneous sign-ups from taking the same one.
   */
  public void lock() {
    jdbc.queryForObject(
        "SELECT pg_advisory_xact_lock(?)",
        (resultSet, rowNumber) -> resultSet.getObject(1),
        SIGN_UP_LOCK);
  }

  public boolean isNicknameTaken(String nickname) {
    return Boolean.TRUE.equals(
        jdbc.queryForObject(
            "SELECT EXISTS (SELECT 1 FROM member_account WHERE lower(nickname) = lower(?))",
            Boolean.class,
            nickname));
  }

  public boolean isNicknameTakenByOther(String nickname, UUID memberId) {
    return Boolean.TRUE.equals(
        jdbc.queryForObject(
            "SELECT EXISTS (SELECT 1 FROM member_account WHERE lower(nickname) = lower(?)"
                + " AND id <> ?)",
            Boolean.class,
            nickname,
            memberId));
  }

  /** The email column is required but not mapped on the entity, so this does not go through JPA. */
  public void create(UUID memberId, String email, String nickname, Instant now) {
    jdbc.update(
        "INSERT INTO member_account (id, email, nickname, created_at) VALUES (?, ?, ?, ?)",
        memberId,
        email,
        nickname,
        Timestamp.from(now));
  }

  /** False when the member already changed the nickname after {@code notAfter}. */
  public boolean changeNickname(UUID memberId, String nickname, Instant now, Instant notAfter) {
    return jdbc.update(
            "UPDATE member_account SET nickname = ?, nickname_changed_at = ? WHERE id = ?"
                + " AND (nickname_changed_at IS NULL OR nickname_changed_at <= ?)",
            nickname,
            Timestamp.from(now),
            memberId,
            Timestamp.from(notAfter))
        == 1;
  }

  /** For a sign-up that has not been verified yet, so it does not count as a change. */
  public void rename(UUID memberId, String nickname) {
    jdbc.update("UPDATE member_account SET nickname = ? WHERE id = ?", nickname, memberId);
  }

  /** Gives a neutral name. The member may choose another one without waiting. */
  @Transactional(propagation = Propagation.MANDATORY)
  public void resetNickname(UUID memberId) {
    lock();
    String nickname;
    do {
      nickname = "회원_" + UUID.randomUUID().toString().substring(0, 8);
    } while (isNicknameTaken(nickname));
    jdbc.update(
        "UPDATE member_account SET nickname = ?, nickname_changed_at = NULL WHERE id = ?",
        nickname,
        memberId);
  }

  public void resetBio(UUID memberId, Instant now) {
    jdbc.update(
        "UPDATE member_profile SET bio = NULL, updated_at = ? WHERE member_id = ?",
        Timestamp.from(now),
        memberId);
  }
}
