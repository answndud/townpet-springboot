package com.townpet.member.api;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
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

  private boolean isNicknameTaken(String nickname) {
    return Boolean.TRUE.equals(
        jdbc.queryForObject(
            "SELECT EXISTS (SELECT 1 FROM member_account WHERE lower(nickname) = lower(?))",
            Boolean.class,
            nickname));
  }

  /** The accounts with this nickname. Accounts from before the check may share one. */
  public List<NicknameHolder> nicknameHolders(String nickname) {
    return jdbc.query(
        "SELECT id, created_at FROM member_account WHERE lower(nickname) = lower(?)",
        (row, number) ->
            new NicknameHolder(
                row.getObject("id", UUID.class), row.getTimestamp("created_at").toInstant()),
        nickname);
  }

  /** Keeps a nickname for an account that someone else tried to sign up with. One per account. */
  public void reserveNickname(UUID memberId, String nickname, Instant now) {
    jdbc.update(
        "INSERT INTO nickname_reservation (member_id, nickname, reserved_at) VALUES (?, ?, ?)"
            + " ON CONFLICT (member_id) DO UPDATE"
            + " SET nickname = excluded.nickname, reserved_at = excluded.reserved_at",
        memberId,
        nickname,
        Timestamp.from(now));
  }

  /** Whether a sign-up with the address of another account than {@code memberId} keeps it. */
  public boolean isNicknameReserved(String nickname, @Nullable UUID memberId, Instant since) {
    return Boolean.TRUE.equals(
        jdbc.queryForObject(
            "SELECT EXISTS (SELECT 1 FROM nickname_reservation WHERE lower(nickname) = lower(?)"
                + " AND reserved_at > ? AND member_id IS DISTINCT FROM CAST(? AS uuid))",
            Boolean.class,
            nickname,
            Timestamp.from(since),
            memberId));
  }

  public record NicknameHolder(UUID memberId, Instant signedUpAt) {}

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

  /** Another sign-up for an address that was never verified: the account starts over. */
  public void signUpAgain(UUID memberId, String nickname, Instant now) {
    jdbc.update(
        "UPDATE member_account SET nickname = ?, created_at = ? WHERE id = ?",
        nickname,
        Timestamp.from(now),
        memberId);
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
