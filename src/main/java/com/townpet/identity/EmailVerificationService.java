package com.townpet.identity;

import com.townpet.common.DomainProblemException;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class EmailVerificationService {
  private final CredentialRepository credentials;
  private final EmailVerificationTokenRepository tokens;
  private final AuthAuditRepository audit;
  private final ApplicationEventPublisher events;
  private final Clock clock;
  private final AccountTokenCipher cipher;
  private final MailDeliveryLog mails;
  private final PasswordEncoder passwords;

  public EmailVerificationService(
      CredentialRepository credentials,
      EmailVerificationTokenRepository tokens,
      AuthAuditRepository audit,
      ApplicationEventPublisher events,
      AccountTokenCipher cipher,
      MailDeliveryLog mails,
      PasswordEncoder passwords,
      Clock clock) {
    this.passwords = passwords;
    this.mails = mails;
    this.credentials = credentials;
    this.tokens = tokens;
    this.audit = audit;
    this.events = events;
    this.cipher = cipher;
    this.clock = clock;
  }

  @Transactional
  public void request(String email) {
    mails.requireRoomForSignUp();
    CredentialEntity credential = credentials.findByEmailIgnoreCase(email.trim()).orElse(null);
    if (credential == null || credential.isLifecycleLocked() || credential.isEmailVerified()) {
      return;
    }

    issue(credential.getMemberId(), credential.getEmail(), Instant.now(clock));
  }

  /** Sends a sign-up its verification link and stops links from earlier sign-ups working. */
  void issueForRegistration(UUID memberId, String email, Instant now) {
    tokens.expireAllByMemberId(memberId, now);
    issue(memberId, email, now);
  }

  /** The page says the same as for a new account, so only the mail can tell the owner. */
  void tellAlreadyRegistered(String email) {
    events.publishEvent(
        new AccountTokenDeliveryRequested(
            AccountTokenPurpose.ALREADY_REGISTERED, email, cipher.encrypt("")));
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

  /**
   * Someone else may have signed up with this address, and its owner must not open an account whose
   * password is theirs. So the link works in the browser of the last sign-up, and elsewhere only
   * with the password chosen there.
   */
  @Transactional
  CredentialEntity confirm(String rawToken, @Nullable String password, @Nullable String browser) {
    Instant now = Instant.now(clock);
    EmailVerificationTokenEntity token =
        tokens
            .findByTokenHashAndExpiresAtAfter(SecureToken.hash(rawToken), now)
            .orElseThrow(AccountLinkExpiredException::new);
    CredentialEntity credential =
        credentials
            .findLockedByMemberId(token.getMemberId())
            .orElseThrow(
                () -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Credential not found"));
    // A new sign-up for this address may have replaced the password while this waited for the lock.
    if (tokens.findByTokenHashAndExpiresAtAfter(token.getTokenHash(), now).isEmpty()) {
      throw new AccountLinkExpiredException();
    }
    if (credential.isLifecycleLocked()) {
      throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Credential lifecycle is locked");
    }

    boolean sameBrowser =
        browser != null && SecureToken.hash(browser).equals(credential.getSignUpBrowserHash());
    if (!sameBrowser) {
      if (password == null) throw new PasswordRequiredException();
      if (!passwords.matches(password, credential.getPasswordHash())) {
        throw new PasswordMismatchException();
      }
    }

    if (!credential.isEmailVerified()) {
      credential.verifyEmail(now);
      audit.save(new AuthAuditEntity(credential.getMemberId(), "EMAIL_VERIFIED", Instant.now(clock)));
    }
    tokens.deleteAllByMemberId(credential.getMemberId());
    return credential;
  }
}

/** The link was opened in another browser than the one of the sign-up. */
final class PasswordRequiredException extends DomainProblemException {
  PasswordRequiredException() {
    super(HttpStatus.BAD_REQUEST, "PASSWORD_REQUIRED");
  }
}
