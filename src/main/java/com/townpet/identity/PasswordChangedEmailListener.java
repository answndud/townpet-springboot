package com.townpet.identity;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;

/** Tells members that their password changed, in case it was not them. */
@Component
@Profile("production | smtp-local")
@ConditionalOnProperty(name = "townpet.email.enabled", havingValue = "true")
class PasswordChangedEmailListener {
  private static final Logger log = LoggerFactory.getLogger(PasswordChangedEmailListener.class);
  private static final DateTimeFormatter KOREAN_TIME =
      DateTimeFormatter.ofPattern("yyyy년 M월 d일 HH:mm").withZone(ZoneId.of("Asia/Seoul"));

  private final JavaMailSender mailSender;
  private final TownpetEmailProperties properties;
  private final CredentialRepository credentials;
  private final MailDeliveryLog deliveries;

  PasswordChangedEmailListener(
      JavaMailSender mailSender,
      TownpetEmailProperties properties,
      CredentialRepository credentials,
      MailDeliveryLog deliveries) {
    this.mailSender = mailSender;
    this.properties = properties;
    this.credentials = credentials;
    this.deliveries = deliveries;
  }

  @ApplicationModuleListener
  void send(PasswordChanged event) {
    CredentialEntity credential = credentials.findByMemberId(event.memberId()).orElse(null);
    if (credential == null) return;
    SimpleMailMessage message = new SimpleMailMessage();
    message.setFrom(properties.from());
    message.setTo(credential.getEmail());
    message.setSubject("TownPet 비밀번호가 바뀌었습니다");
    message.setText(
        KOREAN_TIME.format(event.changedAt())
            + "에 TownPet 비밀번호가 바뀌었습니다.\n\n"
            + "직접 바꿨다면 이 메일은 무시하세요. "
            // The reset page does nothing for a locked account.
            + (credential.isLifecycleLocked()
                ? "바꾼 적이 없다면 서버에서 운영자 비밀번호를 바로 다시 바꾸세요."
                : "바꾼 적이 없다면 아래에서 비밀번호를 바로 다시 설정하세요.\n\n"
                    + properties.publicBaseUrl().resolve("/password/reset")));
    try {
      mailSender.send(message);
      deliveries.record(true);
      log.info("event=password_changed_email outcome=success");
    } catch (MailException exception) {
      deliveries.record(false);
      // The exception text can hold the address.
      log.warn(
          "event=password_changed_email outcome=failure error={}",
          exception.getClass().getSimpleName());
    }
  }
}

record PasswordChanged(UUID memberId, Instant changedAt) {}
