package com.townpet.identity;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class PasswordResetService {
  private static final int MAX_REQUESTS_PER_HOUR = 3;

  private final CredentialRepository credentials;
  private final PasswordResetTokenRepository tokens;
  private final AuthAuditRepository audit;
  private final PasswordEncoder passwordEncoder;
  private final SessionRevocationService sessionRevocation;
  private final ApplicationEventPublisher events;
  private final AccountTokenCipher cipher;
  private final Clock clock;

  public PasswordResetService(
      CredentialRepository credentials,
      PasswordResetTokenRepository tokens,
      AuthAuditRepository audit,
      PasswordEncoder passwordEncoder,
      SessionRevocationService sessionRevocation,
      ApplicationEventPublisher events,
      AccountTokenCipher cipher,
      Clock clock) {
    this.credentials = credentials;
    this.tokens = tokens;
    this.audit = audit;
    this.passwordEncoder = passwordEncoder;
    this.sessionRevocation = sessionRevocation;
    this.events = events;
    this.cipher = cipher;
    this.clock = clock;
  }

  @Transactional
  public void request(String email) {
    CredentialEntity credential = credentials.findByEmailIgnoreCase(email.trim()).orElse(null);
    if (credential == null || credential.isLifecycleLocked()) {
      return;
    }

    Instant now = Instant.now(clock);
    UUID memberId = credential.getMemberId();
    tokens.deleteConsumedOrExpired(memberId, now);
    if (tokens.countByMemberIdAndCreatedAtAfter(memberId, now.minus(1, ChronoUnit.HOURS))
        >= MAX_REQUESTS_PER_HOUR) {
      return;
    }
    String rawToken = SecureToken.create();
    tokens.save(
        new PasswordResetTokenEntity(
            memberId, SecureToken.hash(rawToken), now, now.plus(1, ChronoUnit.HOURS)));
    events.publishEvent(
        new AccountTokenDeliveryRequested(
            AccountTokenPurpose.PASSWORD_RESET, credential.getEmail(), cipher.encrypt(rawToken)));
  }

  @Transactional
  public void confirm(String rawToken, String newPassword) {
    PasswordPolicy.validate(newPassword);
    Instant now = Instant.now(clock);
    PasswordResetTokenEntity token =
        tokens
            .findByTokenHashAndUsedAtIsNullAndExpiresAtAfter(SecureToken.hash(rawToken), now)
            .orElseThrow(
                () ->
                    new ResponseStatusException(
                        HttpStatus.BAD_REQUEST, "Invalid or expired password reset token"));
    CredentialEntity credential =
        credentials
            .findByMemberId(token.getMemberId())
            .orElseThrow(
                () -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid credential"));
    if (credential.isLifecycleLocked()) {
      throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Credential lifecycle is locked");
    }

    credential.changePassword(passwordEncoder.encode(newPassword));
    token.markUsed(now);
    audit.save(new AuthAuditEntity(credential.getMemberId(), "PASSWORD_RESET", Instant.now(clock)));
    tokens.flush();
    tokens.deleteConsumedOrExpired(credential.getMemberId(), now);
    sessionRevocation.revokeAllAfterCommit(credential.getMemberId());
  }

  /** Changes the password of a signed-in member and signs out the member's other devices. */
  @Transactional
  void change(UUID memberId, String currentPassword, String newPassword, String sessionId) {
    CredentialEntity credential =
        credentials
            .findLockedByMemberId(memberId)
            .filter(found -> passwordEncoder.matches(currentPassword, found.getPasswordHash()))
            .orElseThrow(PasswordMismatchException::new);
    // Example accounts are shared by visitors.
    if (credential.isLifecycleLocked()) throw new AccountProtectedException();
    PasswordPolicy.validate(newPassword);

    credential.changePassword(passwordEncoder.encode(newPassword));
    // A reset link that is still in a mailbox must not undo this.
    tokens.deleteByMemberId(memberId);
    audit.save(new AuthAuditEntity(memberId, "PASSWORD_CHANGED", Instant.now(clock)));
    sessionRevocation.revokeOthersAfterCommit(memberId, sessionId);
  }
}
