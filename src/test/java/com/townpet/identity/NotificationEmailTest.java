package com.townpet.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.townpet.notification.api.NotificationEvent;
import com.townpet.support.PostgresSpringTest;
import jakarta.mail.internet.MimeMessage;
import java.net.URI;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@PostgresSpringTest
class NotificationEmailTest {
  private static final String SETTINGS = "/api/v1/members/me/notification-emails";

  @Autowired MockMvc mockMvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired NotificationEmailSettings settings;
  @Autowired CredentialRepository credentials;
  @Autowired MailDeliveryLog deliveries;
  @Autowired Clock clock;

  private final List<MimeMessage> sent = new ArrayList<>();
  private NotificationEmailListener listener;
  private PasswordChangedEmailListener passwordChanged;
  private boolean mailServerDown;
  private JavaMailSenderImpl mailSender;
  private TownpetEmailProperties properties;

  @BeforeEach
  void collectEmails() {
    jdbc.update("DELETE FROM notification_email_sent WHERE sent_at IS NOT NULL");
    mailSender =
        new JavaMailSenderImpl() {
          @Override
          protected void doSend(MimeMessage[] messages, Object[] originals) {
            if (mailServerDown) throw new MailSendException("down");
            sent.addAll(List.of(messages));
          }
        };
    properties =
        new TownpetEmailProperties(
            true, "no-reply@townpet.local", URI.create("https://townpet.example"), "unused");
    listener =
        new NotificationEmailListener(
            mailSender, properties, settings, credentials, deliveries, jdbc, clock);
    passwordChanged =
        new PasswordChangedEmailListener(mailSender, properties, credentials, deliveries);
  }

  @Test
  void onlyChosenNewsIsSentOnceUntilTheMailTurnsItOff() throws Exception {
    UUID member = member("reader", true, false);
    listener.send(event(member, "SIGHTING"));
    assertThat(sent).isEmpty();

    choose(member, true, false).andExpect(status().isOk());
    listener.send(event(member, "REPLY"));
    assertThat(sent).isEmpty();
    NotificationEvent sighting = event(member, "SIGHTING");
    listener.send(sighting);
    listener.send(sighting);

    assertThat(sent).hasSize(1);
    MimeMessage mail = sent.getFirst();
    assertThat(mail.getAllRecipients()[0]).hasToString("reader@example.com");
    assertThat((String) mail.getContent()).contains("https://townpet.example/lost-found/1");
    String unsubscribe = mail.getHeader("List-Unsubscribe", null);
    String token = unsubscribe.substring(unsubscribe.indexOf('=') + 1, unsubscribe.length() - 1);

    // Mail programs send no CSRF token.
    mockMvc
        .perform(
            post(NotificationEmailController.UNSUBSCRIBE_PATH)
                .queryParam("token", token)
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .content("List-Unsubscribe=One-Click"))
        .andExpect(status().isNoContent());

    mockMvc
        .perform(get(SETTINGS).with(user(member.toString()).roles("MEMBER")))
        .andExpect(jsonPath("$.email").value("reader@example.com"))
        .andExpect(jsonPath("$.sightings").value(false));
    listener.send(event(member, "SIGHTING"));
    assertThat(sent).hasSize(1);
  }

  @Test
  void theOwnerOfARegisteredAddressGetsTheWaysIn() throws Exception {
    new SmtpAccountTokenDelivery(mailSender, properties)
        .deliver(AccountTokenPurpose.ALREADY_REGISTERED, "owner@example.com", "");

    assertThat((String) sent.getFirst().getContent())
        .contains("https://townpet.example/login", "https://townpet.example/password/reset");
  }

  @Test
  void aChangedPasswordIsMailedAndEveryMailIsCountedForTheConsole() throws Exception {
    UUID member = member("owner", true, false);
    long delivered = deliveries(true);
    long failed = deliveries(false);

    passwordChanged.send(new PasswordChanged(member, Instant.parse("2026-01-01T15:30:00Z")));
    mailServerDown = true;
    passwordChanged.send(new PasswordChanged(member, Instant.now(clock)));

    assertThat(sent).hasSize(1);
    assertThat(sent.getFirst().getAllRecipients()[0]).hasToString("owner@example.com");
    assertThat((String) sent.getFirst().getContent())
        .contains("2026년 1월 2일 00:30", "https://townpet.example/password/reset");
    assertThat(deliveries(true)).isEqualTo(delivered + 1);
    assertThat(deliveries(false)).isEqualTo(failed + 1);
  }

  private long deliveries(boolean delivered) {
    return Objects.requireNonNull(
        jdbc.queryForObject(
            "SELECT count(*) FROM mail_delivery WHERE delivered = ?", Long.class, delivered));
  }

  @Test
  void unverifiedAndExampleAccountsGetNoEmail() throws Exception {
    UUID unverified = member("unverified", false, false);
    choose(unverified, true, true).andExpect(status().isOk());
    listener.send(event(unverified, "SIGHTING"));

    choose(member("example", true, true), true, true).andExpect(status().isConflict());
    assertThat(sent).isEmpty();
  }

  @Test
  void commentsStopAtTheirLimitWhileSightingsStillArrive() throws Exception {
    UUID member = member("popular", true, false);
    choose(member, true, true).andExpect(status().isOk());

    for (int i = 0; i < 7; i++) listener.send(event(member, "COMMENT"));
    assertThat(sent).hasSize(5);
    listener.send(event(member, "SIGHTING"));
    assertThat(sent).hasSize(6);

    jdbc.update(
        "INSERT INTO notification_email_sent (event_id, member_id, kind, sent_at)"
            + " SELECT gen_random_uuid(), ?, 'COMMENT', now() FROM generate_series(1, 54)",
        member);
    listener.send(event(member, "SIGHTING"));
    assertThat(sent).hasSize(6);
  }

  private ResultActions choose(UUID member, boolean sightings, boolean comments) throws Exception {
    return mockMvc.perform(
        put(SETTINGS)
            .with(user(member.toString()).roles("MEMBER"))
            .with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content(
                "{\"sightings\":%s,\"comments\":%s,\"applications\":false}"
                    .formatted(sightings, comments)));
  }

  private static NotificationEvent event(UUID recipient, String type) {
    return new NotificationEvent(
        recipient, UUID.randomUUID(), null, type, "새 소식", "소식 내용", "/lost-found/1");
  }

  private UUID member(String name, boolean verified, boolean locked) {
    UUID id = UUID.randomUUID();
    String email = name + "@example.com";
    jdbc.update(
        "INSERT INTO member_account (id, email, nickname) VALUES (?, ?, ?)", id, email, name);
    jdbc.update(
        "INSERT INTO identity_credential (id, member_id, email, password_hash, enabled, role,"
            + " lifecycle_locked, email_verified_at)"
            + " VALUES (?, ?, ?, 'unused', true, 'MEMBER', ?, CASE WHEN ? THEN now() END)",
        UUID.randomUUID(),
        id,
        email,
        locked,
        verified);
    return id;
  }
}
