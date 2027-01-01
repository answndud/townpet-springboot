package com.townpet.identity;

import com.townpet.common.DomainProblemException;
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
  private final CredentialRepository credentials;
  private final PasswordResetTokenRepository tokens;
  private final AuthAuditRepository audit;
  private final PasswordEncoder passwordEncoder;
  private final SessionRevocationService sessionRevocation;
  private final ApplicationEventPublisher events;
  private final AccountTokenCipher cipher;
  private final EmailVerificationTokenRepository verificationTokens;
  private final MfaService mfa;
  private final ModeratorAlerts alerts;
  private final Clock clock;

  public PasswordResetService(
      CredentialRepository credentials,
      PasswordResetTokenRepository tokens,
      AuthAuditRepository audit,
      PasswordEncoder passwordEncoder,
      SessionRevocationService sessionRevocation,
      ApplicationEventPublisher events,
      AccountTokenCipher cipher,
      EmailVerificationTokenRepository verificationTokens,
      MfaService mfa,
      ModeratorAlerts alerts,
      Clock clock) {
    this.alerts = alerts;
    this.verificationTokens = verificationTokens;
    this.credentials = credentials;
    this.tokens = tokens;
    this.audit = audit;
    this.passwordEncoder = passwordEncoder;
    this.sessionRevocation = sessionRevocation;
    this.events = events;
    this.cipher = cipher;
    this.mfa = mfa;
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
    String rawToken = SecureToken.create();
    tokens.save(
        new PasswordResetTokenEntity(
            memberId, SecureToken.hash(rawToken), now, now.plus(1, ChronoUnit.HOURS)));
    events.publishEvent(
        new AccountTokenDeliveryRequested(
            AccountTokenPurpose.PASSWORD_RESET, credential.getEmail(), cipher.encrypt(rawToken)));
  }

  @Transactional
  public CredentialEntity confirm(String rawToken, String newPassword) {
    PasswordPolicy.validate(newPassword);
    Instant now = Instant.now(clock);
    PasswordResetTokenEntity token =
        tokens
            .findByTokenHashAndUsedAtIsNullAndExpiresAtAfter(SecureToken.hash(rawToken), now)
            .orElseThrow(AccountLinkExpiredException::new);
    CredentialEntity credential =
        credentials
            .findByMemberId(token.getMemberId())
            .orElseThrow(
                () -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid credential"));
    if (credential.isLifecycleLocked()) {
      throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Credential lifecycle is locked");
    }

    credential.changePassword(passwordEncoder.encode(newPassword));
    audit.save(new AuthAuditEntity(credential.getMemberId(), "PASSWORD_RESET", now));
    // The link was in the mailbox of the address, which is all that the verification asks for.
    if (!credential.isEmailVerified()) {
      credential.verifyEmail(now);
      audit.save(new AuthAuditEntity(credential.getMemberId(), "EMAIL_VERIFIED", now));
      verificationTokens.deleteAllByMemberId(credential.getMemberId());
    }
    alerts.send(credential.getMemberId(), "운영자 계정의 비밀번호를 재설정했습니다");
    events.publishEvent(new PasswordChanged(credential.getMemberId(), now));
    // The other links too: one may be in the hands of whoever made this reset necessary.
    tokens.deleteByMemberId(credential.getMemberId());
    sessionRevocation.revokeAllAfterCommit(credential.getMemberId());
    return credential;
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
    finishChange(memberId, sessionId);
  }

  /**
   * Changes the password of a signed-in moderator. These accounts are locked against reset emails,
   * so this asks for both factors again: a session left open somewhere is not enough.
   */
  @Transactional
  void changeModerator(
      UUID memberId, String currentPassword, String newPassword, String code, String sessionId) {
    CredentialEntity credential =
        credentials
            .findLockedByMemberId(memberId)
            .filter(found -> passwordEncoder.matches(currentPassword, found.getPasswordHash()))
            .orElseThrow(PasswordMismatchException::new);
    PasswordPolicy.validateModerator(newPassword);
    // Last, because a code works only once.
    try {
      mfa.verify(memberId, code);
    } catch (ResponseStatusException exception) {
      // Not 401: the session itself is fine.
      throw new MfaCodeInvalidException();
    }

    credential.changeModeratorPassword(passwordEncoder.encode(newPassword));
    finishChange(memberId, sessionId);
  }

  private void finishChange(UUID memberId, String sessionId) {
    // A reset link that is still in a mailbox must not undo this.
    tokens.deleteByMemberId(memberId);
    Instant now = Instant.now(clock);
    audit.save(new AuthAuditEntity(memberId, "PASSWORD_CHANGED", now));
    events.publishEvent(new PasswordChanged(memberId, now));
    sessionRevocation.revokeOthersAfterCommit(memberId, sessionId);
  }
}

final class MfaCodeInvalidException extends DomainProblemException {
  MfaCodeInvalidException() {
    super(HttpStatus.BAD_REQUEST, "MFA_CODE_INVALID");
  }
}
