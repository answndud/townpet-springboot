package com.townpet.identity;

import com.townpet.common.DomainProblemException;
import com.townpet.common.UuidV7;
import com.townpet.member.api.MemberRegistration;
import com.townpet.member.api.PostingGuard;
import java.text.Normalizer;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Public sign-up. The account cannot sign in until its email is verified. */
@Service
class RegistrationService {
  private static final Pattern NICKNAME = Pattern.compile("[가-힣A-Za-z0-9_]{2,20}");

  private static final Duration NICKNAME_CHANGE_INTERVAL = Duration.ofDays(30);

  /** Names a visitor could take for the operator or for a guest author. */
  private static final List<String> RESERVED_NICKNAME_PARTS =
      List.of("운영자", "운영진", "관리자", "비회원", "탈퇴한", "townpet", "타운펫", "admin", "moderator");

  private final CredentialRepository credentials;
  private final MemberRegistration members;
  private final EmailVerificationService verifications;
  private final PasswordEncoder passwords;
  private final PostingGuard guard;
  private final Clock clock;

  RegistrationService(
      CredentialRepository credentials,
      MemberRegistration members,
      EmailVerificationService verifications,
      PasswordEncoder passwords,
      PostingGuard guard,
      Clock clock) {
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
  void register(String rawEmail, String password, String rawNickname) {
    guard.requireSignUp();
    String email = rawEmail.trim();
    String nickname = Normalizer.normalize(rawNickname.trim(), Normalizer.Form.NFC);
    requireAllowedNickname(nickname);
    PasswordPolicy.validate(password);
    // Hashed before the lookup so that known and unknown addresses take about as long.
    String passwordHash = passwords.encode(password);

    members.lock();
    Instant now = Instant.now(clock);
    CredentialEntity existing = credentials.findByEmailIgnoreCase(email).orElse(null);
    if (existing == null) {
      if (members.isNicknameTaken(nickname)) throw new NicknameTakenException();
      UUID memberId = UuidV7.randomUuid();
      members.create(memberId, email, nickname, now);
      credentials.saveAndFlush(new CredentialEntity(memberId, email, passwordHash));
      verifications.issueForRegistration(memberId, email, now);
      return;
    }

    UUID memberId = existing.getMemberId();
    if (members.isNicknameTakenByOther(nickname, memberId)) throw new NicknameTakenException();
    // Whoever signed up first may not own the address, so the latest sign-up replaces it.
    if (credentials.replaceUnverifiedPassword(memberId, passwordHash) == 0) return;
    members.rename(memberId, nickname);
    verifications.issueForRegistration(memberId, existing.getEmail(), now);
  }

  /** The same rules as at sign-up, once in 30 days. */
  @Transactional
  String changeNickname(UUID memberId, String rawNickname) {
    guard.requireMemberWriting();
    String nickname = Normalizer.normalize(rawNickname.trim(), Normalizer.Form.NFC);
    requireAllowedNickname(nickname);
    members.lock();
    if (members.isNicknameTakenByOther(nickname, memberId)) throw new NicknameTakenException();
    Instant now = Instant.now(clock);
    if (!members.changeNickname(memberId, nickname, now, now.minus(NICKNAME_CHANGE_INTERVAL))) {
      throw new NicknameChangedRecentlyException();
    }
    return nickname;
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
