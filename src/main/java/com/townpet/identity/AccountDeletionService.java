package com.townpet.identity;

import com.townpet.common.DomainProblemException;
import com.townpet.member.api.MemberAccountDeletion;
import com.townpet.member.api.MemberDeparture.OpenActivity;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Lets a member delete the account. Sign-in data goes for good; there is no way back. */
@Service
class AccountDeletionService {
  private final CredentialRepository credentials;
  private final MemberAccountDeletion members;
  private final SessionRevocationService sessions;
  private final PasswordEncoder passwords;
  private final JdbcTemplate jdbc;
  private final Clock clock;

  AccountDeletionService(
      CredentialRepository credentials,
      MemberAccountDeletion members,
      SessionRevocationService sessions,
      PasswordEncoder passwords,
      JdbcTemplate jdbc,
      Clock clock) {
    this.credentials = credentials;
    this.members = members;
    this.sessions = sessions;
    this.passwords = passwords;
    this.jdbc = jdbc;
    this.clock = clock;
  }

  @Transactional(readOnly = true)
  List<OpenActivity> openActivities(UUID memberId) {
    return members.openActivities(memberId);
  }

  @Transactional
  void delete(UUID memberId, String password) {
    CredentialEntity credential =
        credentials
            .findLockedByMemberId(memberId)
            .filter(found -> passwords.matches(password, found.getPasswordHash()))
            .orElseThrow(PasswordMismatchException::new);
    // Example accounts own the example posts and are shared by visitors.
    if (credential.isLifecycleLocked()) throw new AccountProtectedException();
    if (!members.openActivities(memberId).isEmpty()) throw new OpenActivitiesException();

    members.delete(memberId, Instant.now(clock));
    jdbc.update("DELETE FROM password_reset_token WHERE member_id = ?", memberId);
    jdbc.update("DELETE FROM email_verification_token WHERE member_id = ?", memberId);
    jdbc.update("DELETE FROM notification_email_setting WHERE member_id = ?", memberId);
    jdbc.update("DELETE FROM notification_email_sent WHERE member_id = ?", memberId);
    credentials.delete(credential);
    sessions.revokeAllAfterCommit(memberId);
  }
}

final class PasswordMismatchException extends DomainProblemException {
  PasswordMismatchException() {
    super(HttpStatus.BAD_REQUEST, "PASSWORD_MISMATCH");
  }
}

final class AccountProtectedException extends DomainProblemException {
  AccountProtectedException() {
    super(HttpStatus.CONFLICT, "ACCOUNT_PROTECTED");
  }
}

final class OpenActivitiesException extends DomainProblemException {
  OpenActivitiesException() {
    super(HttpStatus.CONFLICT, "OPEN_ACTIVITIES");
  }
}
