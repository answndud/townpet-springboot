package com.townpet.operations.api;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Answers that wait to be mailed to guests. */
@Component
public class GuestInquiryReplies {
  private final JdbcTemplate jdbc;

  GuestInquiryReplies(JdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  public record Reply(String email, String answer, Instant askedAt) {}

  /** Empty when the answer was sent already. Locked, so that it is not sent twice at once. */
  @Transactional(propagation = Propagation.MANDATORY)
  public Optional<Reply> findWaiting(UUID inquiryId) {
    return jdbc
        .query(
            "SELECT reply_email, answer, created_at FROM correction_request WHERE id = ?"
                + " AND reply_status = 'WAITING' AND reply_email IS NOT NULL"
                + " AND answer IS NOT NULL FOR UPDATE",
            (row, number) ->
                new Reply(
                    row.getString("reply_email"),
                    row.getString("answer"),
                    row.getTimestamp("created_at").toInstant()),
            inquiryId)
        .stream()
        .findFirst();
  }

  /** The address has done its job. */
  @Transactional(propagation = Propagation.MANDATORY)
  public void sent(UUID inquiryId) {
    jdbc.update(
        "UPDATE correction_request SET reply_status = 'SENT', reply_email = NULL WHERE id = ?",
        inquiryId);
  }

  /** Keeps the address for another try by an operator. */
  @Transactional(propagation = Propagation.MANDATORY)
  public void failed(UUID inquiryId) {
    jdbc.update("UPDATE correction_request SET reply_status = 'FAILED' WHERE id = ?", inquiryId);
  }
}
