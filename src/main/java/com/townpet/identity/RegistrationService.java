package com.townpet.identity;

import com.townpet.common.DomainProblemException;
import com.townpet.common.RequestRateLimiter;
import com.townpet.common.UuidV7;
import com.townpet.member.api.MemberRegistration;
import com.townpet.member.api.PostingGuard;
import com.townpet.notification.api.NotificationEvent;
import com.townpet.operations.api.PolicyConsents;
import java.text.Normalizer;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.lang.Nullable;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Public sign-up. The account cannot sign in until its email is verified. */
@Service
class RegistrationService {
  private static final Pattern NICKNAME = Pattern.compile("[가-힣A-Za-z0-9_]{2,20}");

  private static final int MAX_SIGN_UPS_PER_HOUR = 5;

  private static final Duration NICKNAME_CHANGE_INTERVAL = Duration.ofDays(30);

  /** How long a sign-up without a verified email keeps its nickname from others. */
  private static final Duration UNVERIFIED_KEEPS_NICKNAME = Duration.ofDays(7);

  /** Names a visitor could take for the operator or for a guest author. */
  private static final List<String> RESERVED_NICKNAME_PARTS =
      List.of("운영자", "운영진", "관리자", "비회원", "탈퇴한", "townpet", "타운펫", "admin", "moderator");

  private final CredentialRepository credentials;
  private final MemberRegistration members;
  private final EmailVerificationService verifications;
  private final PasswordEncoder passwords;
  private final PostingGuard guard;
  private final MailDeliveryLog mails;
  private final RequestRateLimiter rateLimiter;
  private final PolicyConsents consents;
  private final ApplicationEventPublisher events;
  private final Clock clock;

  RegistrationService(
      CredentialRepository credentials,
      MemberRegistration members,
      EmailVerificationService verifications,
      PasswordEncoder passwords,
      PostingGuard guard,
      MailDeliveryLog mails,
      RequestRateLimiter rateLimiter,
      PolicyConsents consents,
      ApplicationEventPublisher events,
      Clock clock) {
    this.events = events;
    this.consents = consents;
    this.mails = mails;
    this.rateLimiter = rateLimiter;
    this.guard = guard;
    this.credentials = credentials;
    this.members = members;
    this.verifications = verifications;
    this.passwords = passwords;
    this.clock = clock;
  }

  /**
   * Creates the account and sends the verification link. An address that already has an account
   * gets the same outcome, so the response never tells who is a member.
   */
  @Transactional
  void register(
      String clientAddress,
      String browserHash,
      String rawEmail,
      String password,
      String rawNickname,
      PolicyConsents.Versions agreed) {
    guard.requireSignUp();
    consents.requireCurrent(agreed);
    mails.requireRoomForSignUp();
    // Rolled back with a sign-up that is refused below, for example for a taken nickname.
    if (!rateLimiter.acquire(
        "registration-accepted-ip", clientAddress, MAX_SIGN_UPS_PER_HOUR, Duration.ofHours(1))) {
      throw new SignUpLimitException();
    }
    AccountMailLimitException.requireDailyCapacity(rateLimiter, clientAddress);
    String email = rawEmail.trim();
    String nickname = Normalizer.normalize(rawNickname.trim(), Normalizer.Form.NFC);
    requireAllowedNickname(nickname);
    PasswordPolicy.validate(password);
    // Hashed before the lookup so that known and unknown addresses take about as long.
    String passwordHash = passwords.encode(password);

    members.lock();
    Instant now = Instant.now(clock);
    CredentialEntity existing = credentials.findByEmailIgnoreCase(email).orElse(null);
    requireUnreservedNickname(nickname, existing == null ? null : existing.getMemberId(), now);
    if (existing == null) {
      UUID memberId = UuidV7.randomUuid();
      requireFreeNickname(nickname, memberId, now);
      members.create(memberId, email, nickname, now);
      CredentialEntity created = new CredentialEntity(memberId, email, passwordHash);
      created.signedUpIn(browserHash);
      credentials.saveAndFlush(created);
      consents.record(memberId, agreed, now);
      verifications.issueForRegistration(memberId, email, now);
      return;
    }

    UUID memberId = existing.getMemberId();
    if (existing.isEmailVerified() || existing.isLifecycleLocked()) {
      // The owner's own nickname is taken too: accepting it would tell whose address this is.
      requireFreeNickname(nickname, null, now);
      // As if the account had been created, so that a second attempt gets the same answer too.
      members.reserveNickname(memberId, nickname, now);
      if (!existing.isLifecycleLocked()
          && rateLimiter.acquire(
              "already-registered-mail",
              AccountMailLimitException.accountKey(email),
              1,
              Duration.ofDays(1))) {
        verifications.tellAlreadyRegistered(existing.getEmail());
      }
      return;
    }
    requireFreeNickname(nickname, memberId, now);
    // Whoever signed up first may not own the address, so the latest sign-up replaces it.
    if (credentials.replaceUnverifiedPassword(memberId, passwordHash, browserHash) == 0) return;
    members.signUpAgain(memberId, nickname, now);
    consents.record(memberId, agreed, now);
    verifications.issueForRegistration(memberId, existing.getEmail(), now);
  }

  /** The same rules as at sign-up, once in 30 days. */
  @Transactional
  String changeNickname(UUID memberId, String rawNickname) {
    guard.requireMemberWriting();
    String nickname = Normalizer.normalize(rawNickname.trim(), Normalizer.Form.NFC);
    requireAllowedNickname(nickname);
    members.lock();
    Instant now = Instant.now(clock);
    requireUnreservedNickname(nickname, memberId, now);
    requireFreeNickname(nickname, memberId, now);
    if (!members.changeNickname(memberId, nickname, now, now.minus(NICKNAME_CHANGE_INTERVAL))) {
      throw new NicknameChangedRecentlyException();
    }
    return nickname;
  }

  /**
   * A sign-up that was not verified in time gives its nickname up to whoever wants it. The account
   * stays and can still be verified; its owner then finds a neutral name and the notice.
   */
  private void requireUnreservedNickname(String nickname, @Nullable UUID memberId, Instant now) {
    if (members.isNicknameReserved(nickname, memberId, now.minus(UNVERIFIED_KEEPS_NICKNAME))) {
      throw new NicknameTakenException();
    }
  }

  private void requireFreeNickname(String nickname, @Nullable UUID memberId, Instant now) {
    List<UUID> holders =
        members.nicknameHolders(nickname).stream()
            .filter(holder -> !holder.memberId().equals(memberId))
            .map(
                holder -> {
                  if (holder.signedUpAt().isAfter(now.minus(UNVERIFIED_KEEPS_NICKNAME))
                      || !isUnverified(holder.memberId())) {
                    throw new NicknameTakenException();
                  }
                  return holder.memberId();
                })
            .toList();
    for (UUID holder : holders) {
      members.resetNickname(holder);
      events.publishEvent(
          new NotificationEvent(
              holder,
              UuidV7.randomUuid(),
              null,
              "ACCOUNT",
              "닉네임을 새로 정해 주세요",
              "가입한 뒤 7일 안에 이메일을 인증하지 않아 다른 회원이 \"" + nickname + "\" 닉네임을 쓰고 있습니다.",
              "/profile"));
    }
  }

  /** Locks the credential, because its owner may be opening the verification link right now. */
  private boolean isUnverified(UUID memberId) {
    return credentials
        .findLockedByMemberId(memberId)
        .filter(credential -> !credential.isEmailVerified() && !credential.isLifecycleLocked())
        .isPresent();
  }

  private void requireAllowedNickname(String nickname) {
    String lowerCase = nickname.toLowerCase(Locale.ROOT);
    if (!NICKNAME.matcher(nickname).matches()
        || RESERVED_NICKNAME_PARTS.stream().anyMatch(lowerCase::contains)
        || guard.hasBannedWord(nickname)) {
      throw new NicknameNotAllowedException();
    }
  }
}

final class NicknameTakenException extends DomainProblemException {
  NicknameTakenException() {
    super(HttpStatus.CONFLICT, "NICKNAME_TAKEN");
  }
}

final class NicknameChangedRecentlyException extends DomainProblemException {
  NicknameChangedRecentlyException() {
    super(HttpStatus.CONFLICT, "NICKNAME_CHANGED_RECENTLY");
  }
}

final class NicknameNotAllowedException extends DomainProblemException {
  NicknameNotAllowedException() {
    super(HttpStatus.BAD_REQUEST, "NICKNAME_NOT_ALLOWED");
  }
}

/** Too many accounts were made from one network address. */
final class SignUpLimitException extends DomainProblemException {
  SignUpLimitException() {
    super(HttpStatus.TOO_MANY_REQUESTS, "SIGN_UP_LIMIT");
  }
}
