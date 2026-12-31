package com.townpet.relationship;

import com.townpet.common.DomainProblemException;
import com.townpet.common.UuidV7;
import com.townpet.member.api.MemberDirectory;
import com.townpet.notification.api.NotificationEvent;
import com.townpet.relationship.api.BlockDirectory;
import com.townpet.relationship.api.ContactAgreement;
import com.townpet.relationship.api.ContactAgreement.Kind;
import com.townpet.relationship.api.ContactAgreement.Parties;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.lang.Nullable;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The note that the two members of an agreement share, for a phone number or a meeting place. */
@Service
class ContactMemos {
  private static final Logger log = LoggerFactory.getLogger(ContactMemos.class);

  /** The privacy policy names this period. */
  private static final Duration KEPT = Duration.ofDays(90);

  private final List<ContactAgreement> agreements;
  private final BlockDirectory blocks;
  private final MemberDirectory members;
  private final JdbcTemplate jdbc;
  private final ApplicationEventPublisher events;
  private final Clock clock;

  ContactMemos(
      List<ContactAgreement> agreements,
      BlockDirectory blocks,
      MemberDirectory members,
      JdbcTemplate jdbc,
      ApplicationEventPublisher events,
      Clock clock) {
    this.agreements = agreements;
    this.blocks = blocks;
    this.members = members;
    this.jdbc = jdbc;
    this.events = events;
    this.clock = clock;
  }

  @Transactional(readOnly = true)
  Memo read(UUID member, Kind kind, UUID id) {
    return memo(member, kind, id, requireParty(member, kind, id));
  }

  /** An empty text erases the note. The other member is told, but not what it says. */
  @Transactional
  Memo write(UUID member, Kind kind, UUID id, String body, long version) {
    Parties parties = requireParty(member, kind, id);
    // What an earlier pair left on the same listing.
    jdbc.update(
        "DELETE FROM contact_memo WHERE kind = ? AND agreement_id = ?"
            + " AND (owner_member_id <> ? OR partner_member_id <> ?)",
        kind.name(),
        id,
        parties.ownerId(),
        parties.partnerId());
    Timestamp now = Timestamp.from(Instant.now(clock));
    int saved =
        version == 0
            ? jdbc.update(
                "INSERT INTO contact_memo (kind, agreement_id, owner_member_id, partner_member_id,"
                    + " body, updated_by, updated_at, version) VALUES (?, ?, ?, ?, ?, ?, ?, 1)"
                    + " ON CONFLICT DO NOTHING",
                kind.name(),
                id,
                parties.ownerId(),
                parties.partnerId(),
                body,
                member,
                now)
            : jdbc.update(
                "UPDATE contact_memo SET body = ?, updated_by = ?, updated_at = ?,"
                    + " version = version + 1 WHERE kind = ? AND agreement_id = ? AND version = ?",
                body,
                member,
                now,
                kind.name(),
                id,
                version);
    if (saved != 1) throw new ContactMemoConflictException();
    if (!body.isEmpty()) {
      events.publishEvent(
          new NotificationEvent(
              other(parties, member),
              UuidV7.randomUuid(),
              member,
              kind.name(),
              "연락 메모가 바뀌었습니다",
              "\"" + parties.title() + "\"의 연락 메모를 확인해 주세요.",
              parties.path()));
    }
    return memo(member, kind, id, parties);
  }

  /** Removes the notes of agreements that have ended, and those nobody touched for a long time. */
  @Scheduled(fixedDelayString = "PT6H")
  void deleteEnded() {
    Instant oldest = Instant.now(clock).minus(KEPT);
    int deleted = 0;
    for (Row row :
        jdbc.query(
            "SELECT kind, agreement_id, owner_member_id, partner_member_id, updated_at"
                + " FROM contact_memo",
            (found, index) ->
                new Row(
                    Kind.valueOf(found.getString("kind")),
                    found.getObject("agreement_id", UUID.class),
                    found.getObject("owner_member_id", UUID.class),
                    found.getObject("partner_member_id", UUID.class),
                    found.getTimestamp("updated_at")))) {
      boolean current =
          find(row.kind(), row.id())
              .filter(
                  parties ->
                      parties.ownerId().equals(row.ownerId())
                          && parties.partnerId().equals(row.partnerId()))
              .isPresent();
      if (current && row.updatedAt().toInstant().isAfter(oldest)) continue;
      deleted +=
          jdbc.update(
              "DELETE FROM contact_memo WHERE kind = ? AND agreement_id = ? AND updated_at = ?",
              row.kind().name(),
              row.id(),
              row.updatedAt());
    }
    log.info("event=scheduled_job job=contact_memo_cleanup outcome=success deleted={}", deleted);
  }

  /** Everyone else gets the answer of an agreement that does not exist. */
  private Parties requireParty(UUID member, Kind kind, UUID id) {
    return find(kind, id)
        .filter(parties -> member.equals(parties.ownerId()) || member.equals(parties.partnerId()))
        .filter(parties -> !blocks.isBlocked(parties.ownerId(), parties.partnerId()))
        .orElseThrow(ContactMemoNotFoundException::new);
  }

  private Optional<Parties> find(Kind kind, UUID id) {
    return agreements.stream()
        .filter(agreement -> agreement.kind() == kind)
        .findFirst()
        .flatMap(agreement -> agreement.find(id));
  }

  private Memo memo(UUID member, Kind kind, UUID id, Parties parties) {
    UUID partner = other(parties, member);
    String nickname = members.nicknames(List.of(partner)).getOrDefault(partner, "회원");
    return jdbc
        .query(
            "SELECT body, updated_by, updated_at, version FROM contact_memo WHERE kind = ?"
                + " AND agreement_id = ? AND owner_member_id = ? AND partner_member_id = ?",
            (row, index) ->
                new Memo(
                    nickname,
                    row.getString("body"),
                    member.equals(row.getObject("updated_by", UUID.class)),
                    row.getTimestamp("updated_at").toInstant(),
                    row.getLong("version")),
            kind.name(),
            id,
            parties.ownerId(),
            parties.partnerId())
        .stream()
        .findFirst()
        .orElseGet(() -> new Memo(nickname, "", false, null, 0));
  }

  private static UUID other(Parties parties, UUID member) {
    return member.equals(parties.ownerId()) ? parties.partnerId() : parties.ownerId();
  }

  private record Row(Kind kind, UUID id, UUID ownerId, UUID partnerId, Timestamp updatedAt) {}

  /** {@code version} is 0 while there is no note. */
  record Memo(
      String partnerNickname,
      String body,
      boolean writtenByMe,
      @Nullable Instant updatedAt,
      long version) {}
}

final class ContactMemoNotFoundException extends DomainProblemException {
  ContactMemoNotFoundException() {
    super(HttpStatus.NOT_FOUND, "CONTACT_MEMO_NOT_FOUND");
  }
}

final class ContactMemoConflictException extends DomainProblemException {
  ContactMemoConflictException() {
    super(HttpStatus.CONFLICT, "CONTACT_MEMO_CONFLICT");
  }
}
