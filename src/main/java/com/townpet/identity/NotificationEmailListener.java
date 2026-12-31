package com.townpet.identity;

import com.townpet.identity.NotificationEmailSettings.Choice;
import com.townpet.notification.api.NotificationEvent;
import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import java.net.URI;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.lang.Nullable;
import org.springframework.mail.MailException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;

/**
 * Sends a notification by email as well, to members who asked for it.
 *
 * <p>The mail provider allows 100 emails a day, and sign-up and password emails need their share.
 * Beyond the limits below, and when sending fails, the member still has the notification on the
 * site, so nothing is sent again.
 */
@Component
@Profile("production | smtp-local")
@ConditionalOnProperty(name = "townpet.email.enabled", havingValue = "true")
class NotificationEmailListener {
  private static final Logger log = LoggerFactory.getLogger(NotificationEmailListener.class);
  private static final Duration DAY = Duration.ofDays(1);

  private final JavaMailSender mailSender;
  private final TownpetEmailProperties properties;
  private final NotificationEmailSettings settings;
  private final CredentialRepository credentials;
  private final MailDeliveryLog deliveries;
  private final JdbcTemplate jdbc;
  private final Clock clock;

  NotificationEmailListener(
      JavaMailSender mailSender,
      TownpetEmailProperties properties,
      NotificationEmailSettings settings,
      CredentialRepository credentials,
      MailDeliveryLog deliveries,
      JdbcTemplate jdbc,
      Clock clock) {
    this.mailSender = mailSender;
    this.properties = properties;
    this.settings = settings;
    this.credentials = credentials;
    this.deliveries = deliveries;
    this.jdbc = jdbc;
    this.clock = clock;
  }

  @ApplicationModuleListener
  void send(NotificationEvent event) {
    UUID member = event.recipientMemberId();
    Kind kind = Kind.of(event.type());
    if (kind == null || member.equals(event.actorMemberId())) return;
    if (!kind.isChosenIn(settings.find(member))) return;
    Instant now = Instant.now(clock);
    CredentialEntity credential =
        credentials
            .findByMemberId(member)
            .filter(found -> found.isEmailVerified() && !found.isLifecycleLocked())
            .filter(found -> !found.isSuspended(now))
            .orElse(null);
    if (credential == null) return;
    if (isOverLimit(kind, member, now)) {
      log.warn("event=notification_email outcome=over_limit kind={}", kind);
      return;
    }
    if (!recordOnce(event.eventId(), member, kind, now)) return;
    try {
      mailSender.send(message(event, member, credential.getEmail()));
      deliveries.record(true);
      log.info("event=notification_email outcome=success kind={}", kind);
    } catch (MailException | MessagingException exception) {
      deliveries.record(false);
      // The exception text can hold the address.
      log.warn(
          "event=notification_email outcome=failure kind={} error={}",
          kind,
          exception.getClass().getSimpleName());
    }
  }

  private boolean isOverLimit(Kind kind, UUID member, Instant now) {
    Timestamp dayAgo = Timestamp.from(now.minus(DAY));
    jdbc.update("DELETE FROM notification_email_sent WHERE sent_at < ?", dayAgo);
    return count("SELECT count(*) FROM notification_email_sent WHERE sent_at >= ?", dayAgo)
            >= kind.perDay
        || count(
                "SELECT count(*) FROM notification_email_sent"
                    + " WHERE sent_at >= ? AND member_id = ? AND kind = ?",
                dayAgo,
                member,
                kind.name())
            >= kind.perMemberAndDay;
  }

  private int count(String sql, Object... arguments) {
    Integer rows = jdbc.queryForObject(sql, Integer.class, arguments);
    return rows == null ? 0 : rows;
  }

  private boolean recordOnce(UUID eventId, UUID member, Kind kind, Instant now) {
    return jdbc.update(
            "INSERT INTO notification_email_sent (event_id, member_id, kind, sent_at)"
                + " VALUES (?, ?, ?, ?) ON CONFLICT (event_id) DO NOTHING",
            eventId,
            member,
            kind.name(),
            Timestamp.from(now))
        == 1;
  }

  private MimeMessage message(NotificationEvent event, UUID member, String recipient)
      throws MessagingException {
    String token =
        jdbc.queryForObject(
            "SELECT unsubscribe_token FROM notification_email_setting WHERE member_id = ?",
            String.class,
            member);
    URI site = properties.publicBaseUrl();
    String path = event.targetPath() == null ? "/notifications" : event.targetPath();
    MimeMessage message = mailSender.createMimeMessage();
    MimeMessageHelper helper = new MimeMessageHelper(message, "UTF-8");
    helper.setFrom(properties.from());
    helper.setTo(recipient);
    helper.setSubject("[TownPet] " + event.title());
    helper.setText(
        event.body()
            + "\n\n"
            + site.resolve(path)
            + "\n\n알림 메일을 그만 받으려면 아래 링크를 누르세요.\n"
            + site.resolve("/unsubscribe?token=" + token));
    // Mail programs show their own unsubscribe button for these two headers (RFC 8058).
    message.setHeader(
        "List-Unsubscribe",
        "<" + site.resolve(NotificationEmailController.UNSUBSCRIBE_PATH + "?token=" + token) + ">");
    message.setHeader("List-Unsubscribe-Post", "List-Unsubscribe=One-Click");
    return message;
  }

  /** Lost pets come first: the other kinds stop earlier. */
  private enum Kind {
    SIGHTING(60, 20),
    COMMENT(40, 5),
    APPLICATION(40, 5);

    private final int perDay;
    private final int perMemberAndDay;

    Kind(int perDay, int perMemberAndDay) {
      this.perDay = perDay;
      this.perMemberAndDay = perMemberAndDay;
    }

    @Nullable
    static Kind of(String notificationType) {
      return switch (notificationType) {
        case "SIGHTING" -> SIGHTING;
        case "COMMENT", "REPLY" -> COMMENT;
        case "GATHERING", "CARE", "VOLUNTEER", "MARKETPLACE" -> APPLICATION;
        default -> null;
      };
    }

    boolean isChosenIn(Choice choice) {
      return switch (this) {
        case SIGHTING -> choice.sightings();
        case COMMENT -> choice.comments();
        case APPLICATION -> choice.applications();
      };
    }
  }
}
