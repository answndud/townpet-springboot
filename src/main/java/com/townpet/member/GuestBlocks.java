package com.townpet.member;

import com.townpet.common.DomainProblemException;
import com.townpet.common.GuestSender;
import com.townpet.common.UuidV7;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** Guests who may not write for a while, found by something they wrote. */
@Component
public class GuestBlocks {
  private static final Logger log = LoggerFactory.getLogger(GuestBlocks.class);

  /** Short, because people on one network or mobile carrier can share an address. */
  static final Duration LENGTH = Duration.ofDays(7);

  private final JdbcTemplate jdbc;
  private final Clock clock;

  GuestBlocks(JdbcTemplate jdbc, Clock clock) {
    this.jdbc = jdbc;
    this.clock = clock;
  }

  enum Kind {
    PUBLICATION,
    COMMENT
  }

  public boolean isBlocked(GuestSender sender) {
    return Boolean.TRUE.equals(
        jdbc.queryForObject(
            "SELECT EXISTS (SELECT 1 FROM guest_block WHERE sender_key = ? AND expires_at > ?)",
            Boolean.class,
            sender.key(),
            Timestamp.from(Instant.now(clock))));
  }

  /** Blocking someone who is blocked already starts the time over. */
  @Transactional
  void block(Kind kind, UUID contentId, UUID moderator) {
    List<@Nullable String> senders =
        jdbc.query(
            "SELECT sender_key FROM guest_content_sender WHERE kind = ? AND id = ?",
            (row, index) -> row.getString("sender_key"),
            kind.name(),
            contentId);
    if (senders.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
    String sender = senders.getFirst();
    if (sender == null) throw new SenderUnknownException();
    Instant now = Instant.now(clock);
    jdbc.update(
        "INSERT INTO guest_block (id, sender_key, content_kind, content_id, created_at, expires_at)"
            + " VALUES (?, ?, ?, ?, ?, ?) ON CONFLICT (sender_key) DO UPDATE SET"
            + " content_kind = excluded.content_kind, content_id = excluded.content_id,"
            + " created_at = excluded.created_at, expires_at = excluded.expires_at",
        UuidV7.randomUuid(),
        sender,
        kind.name(),
        contentId,
        Timestamp.from(now),
        Timestamp.from(now.plus(LENGTH)));
    record(moderator, kind.name(), contentId, "GUEST_BLOCKED", LENGTH.toDays() + "일");
  }

  @Transactional
  void unblock(UUID id, UUID moderator) {
    Block block =
        list().stream()
            .filter(candidate -> candidate.id().equals(id))
            .findFirst()
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    jdbc.update("DELETE FROM guest_block WHERE id = ?", id);
    record(moderator, block.kind(), block.contentId(), "GUEST_UNBLOCKED", "운영자 판단");
  }

  List<Block> list() {
    return jdbc.query(
        "SELECT b.id, b.content_kind, b.content_id, i.title, b.created_at, b.expires_at"
            + " FROM guest_block b LEFT JOIN moderated_item i"
            + " ON i.kind = b.content_kind AND i.id = b.content_id"
            + " WHERE b.expires_at > ? ORDER BY b.created_at DESC, b.id DESC",
        (row, index) ->
            new Block(
                row.getObject("id", UUID.class),
                row.getString("content_kind"),
                row.getObject("content_id", UUID.class),
                row.getString("title"),
                row.getTimestamp("created_at").toInstant(),
                row.getTimestamp("expires_at").toInstant()),
        Timestamp.from(Instant.now(clock)));
  }

  @Scheduled(fixedDelayString = "PT6H")
  void deleteExpired() {
    int deleted =
        jdbc.update(
            "DELETE FROM guest_block WHERE expires_at <= ?", Timestamp.from(Instant.now(clock)));
    log.info("event=scheduled_job job=guest_block_cleanup outcome=success deleted={}", deleted);
  }

  private void record(UUID moderator, String kind, UUID contentId, String action, String reason) {
    jdbc.update(
        "INSERT INTO moderation_action (id, actor_member_id, target_type, target_id, action, reason)"
            + " VALUES (?, ?, ?, ?, ?, ?)",
        UuidV7.randomUuid(),
        moderator,
        kind,
        contentId,
        action,
        reason);
  }

  record Block(
      UUID id,
      String kind,
      UUID contentId,
      @Nullable String title,
      Instant createdAt,
      Instant expiresAt) {}

  /** Written more than 30 days ago, or before senders were kept. */
  static final class SenderUnknownException extends DomainProblemException {
    SenderUnknownException() {
      super(HttpStatus.CONFLICT, "SENDER_UNKNOWN");
    }
  }
}
