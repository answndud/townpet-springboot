package com.townpet.identity;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class EmailVerificationService {
  private static final int MAX_REQUESTS_PER_HOUR = 3;
  private final CredentialRepository credentials;
  private final EmailVerificationTokenRepository tokens;
  private final AuthAuditRepository audit;
  private final ApplicationEventPublisher events;
  private final Clock clock;
  private final AccountTokenCipher cipher;

  public EmailVerificationService(
      CredentialRepository credentials,
      EmailVerificationTokenRepository tokens,
      AuthAuditRepository audit,
      ApplicationEventPublisher events,
      AccountTokenCipher cipher,
      Clock clock) {
    this.credentials = credentials;
    this.tokens = tokens;
    this.audit = audit;
    this.events = events;
    this.cipher = cipher;
    this.clock = clock;
  }

  @Transactional
  public void request(String email) {
    CredentialEntity credential = credentials.findByEmailIgnoreCase(email.trim()).orElse(null);
    if (credential == null || credential.isLifecycleLocked() || credential.isEmailVerified()) {
      return;
    }

    Instant now = Instant.now(clock);
    UUID memberId = credential.getMemberId();
    if (tokens.countByMemberIdAndCreatedAtAfter(memberId, now.minus(1, ChronoUnit.HOURS))
        >= MAX_REQUESTS_PER_HOUR) {
      return;
    }
    issue(memberId, credential.getEmail(), now);
  }

  /** Sends a sign-up its verification link and stops links from earlier sign-ups working. */
  void issueForRegistration(UUID memberId, String email, Instant now) {
    tokens.expireAllByMemberId(memberId, now);
    issue(memberId, email, now);
  }

  private void issue(UUID memberId, String email, Instant now) {
    String rawToken = SecureToken.create();
    tokens.save(
        new EmailVerificationTokenEntity(
            memberId, SecureToken.hash(rawToken), now, now.plus(1, ChronoUnit.HOURS)));
    events.publishEvent(
        new AccountTokenDeliveryRequested(
            AccountTokenPurpose.EMAIL_VERIFICATION, email, cipher.encrypt(rawToken)));
  }

  @Transactional
  public void confirm(String rawToken) {
    Instant now = Instant.now(clock);
    EmailVerificationTokenEntity token =
        tokens
            .findByTokenHashAndExpiresAtAfter(SecureToken.hash(rawToken), now)
            .orElseThrow(
                () ->
                    new ResponseStatusException(
                        HttpStatus.BAD_REQUEST, "Invalid or expired email verification token"));
    CredentialEntity credential =
        credentials
            .findLockedByMemberId(token.getMemberId())
            .orElseThrow(
                () -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Credential not found"));
    // A new sign-up for this address may have replaced the password while this waited for the lock.
    if (tokens.findByTokenHashAndExpiresAtAfter(token.getTokenHash(), now).isEmpty()) {
      throw new ResponseStatusException(
          HttpStatus.BAD_REQUEST, "Invalid or expired email verification token");
    }
    if (credential.isLifecycleLocked()) {
      throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Credential lifecycle is locked");
    }

    if (!credential.isEmailVerified()) {
      credential.verifyEmail(now);
      audit.save(new AuthAuditEntity(credential.getMemberId(), "EMAIL_VERIFIED", Instant.now(clock)));
    }
    tokens.deleteAllByMemberId(credential.getMemberId());
  }
}
