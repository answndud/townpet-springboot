package com.townpet.identity;

import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** Which notifications a member also wants by email. Everything is off until the member asks. */
@Service
class NotificationEmailSettings {
  private static final Choice NONE = new Choice(false, false, false);

  private final JdbcTemplate jdbc;
  private final CredentialRepository credentials;

  NotificationEmailSettings(JdbcTemplate jdbc, CredentialRepository credentials) {
    this.jdbc = jdbc;
    this.credentials = credentials;
  }

  Choice find(UUID memberId) {
    List<Choice> found =
        jdbc.query(
            "SELECT sightings, comments, applications FROM notification_email_setting"
                + " WHERE member_id = ?",
            (row, index) ->
                new Choice(
                    row.getBoolean("sightings"),
                    row.getBoolean("comments"),
                    row.getBoolean("applications")),
            memberId);
    return found.isEmpty() ? NONE : found.getFirst();
  }

  String address(UUID memberId) {
    return credentials
        .findByMemberId(memberId)
        .map(CredentialEntity::getEmail)
        .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
  }

  @Transactional
  Choice save(UUID memberId, Choice choice) {
    // Example accounts have no mailbox.
    if (credentials
        .findLockedByMemberId(memberId)
        .filter(credential -> !credential.isLifecycleLocked())
        .isEmpty()) {
      throw new AccountProtectedException();
    }
    jdbc.update(
        """
        INSERT INTO notification_email_setting
            (member_id, sightings, comments, applications, unsubscribe_token)
        VALUES (?, ?, ?, ?, ?)
        ON CONFLICT (member_id) DO UPDATE
        SET sightings = EXCLUDED.sightings,
            comments = EXCLUDED.comments,
            applications = EXCLUDED.applications
        """,
        memberId,
        choice.sightings(),
        choice.comments(),
        choice.applications(),
        SecureToken.create());
    return choice;
  }

  /** An unknown token changes nothing and is not reported. */
  void turnOff(String unsubscribeToken) {
    jdbc.update(
        "UPDATE notification_email_setting"
            + " SET sightings = false, comments = false, applications = false"
            + " WHERE unsubscribe_token = ?",
        unsubscribeToken);
  }

  record Choice(boolean sightings, boolean comments, boolean applications) {}
}
