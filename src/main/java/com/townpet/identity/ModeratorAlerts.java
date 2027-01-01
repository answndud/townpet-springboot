package com.townpet.identity;

import com.townpet.notification.api.OperatorAlert;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Tells the operators that someone got into an operator account, in case it was not them. */
@Component
class ModeratorAlerts {
  private final CredentialRepository credentials;
  private final ApplicationEventPublisher events;

  ModeratorAlerts(CredentialRepository credentials, ApplicationEventPublisher events) {
    this.credentials = credentials;
    this.events = events;
  }

  /** Does nothing for other members. The event is only delivered from inside a transaction. */
  @Transactional
  void send(UUID memberId, String title) {
    boolean moderator =
        credentials
            .findByMemberId(memberId)
            .filter(credential -> "MODERATOR".equals(credential.getRole()))
            .isPresent();
    if (!moderator) return;
    events.publishEvent(
        new OperatorAlert(
            "OPERATOR_ACCOUNT",
            title,
            "직접 한 일이 아니면 운영자 비밀번호를 바로 바꿔 주세요.",
            "/admin/auth-audits"));
  }
}
