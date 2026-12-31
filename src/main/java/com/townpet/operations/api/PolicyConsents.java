package com.townpet.operations.api;

import com.townpet.common.DomainProblemException;
import com.townpet.member.api.MemberDeparture;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Which version of the terms and the privacy policy a member agreed to, and when. */
@Component
public class PolicyConsents implements MemberDeparture {
  private final JdbcTemplate jdbc;

  PolicyConsents(JdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  /** The versions that the sign-up page showed. */
  public record Versions(int terms, int privacy) {}

  /** Refuses a consent to a text that is no longer public. Holds the texts until the commit. */
  @Transactional(propagation = Propagation.MANDATORY)
  public void requireCurrent(Versions agreed) {
    int current =
        jdbc.queryForList(
                "SELECT policy_key FROM policy_document WHERE (policy_key = 'TERMS' AND version = ?)"
                    + " OR (policy_key = 'PRIVACY' AND version = ?) FOR SHARE",
                String.class,
                agreed.terms(),
                agreed.privacy())
            .size();
    if (current != 2) throw new PolicyChangedException();
  }

  /** Replaces the consent of an earlier sign-up that nobody verified. */
  @Transactional(propagation = Propagation.MANDATORY)
  public void record(UUID memberId, Versions agreed, Instant at) {
    onDeparture(memberId);
    jdbc.update(
        "INSERT INTO member_policy_consent (member_id, policy_key, version, agreed_at)"
            + " VALUES (?, 'TERMS', ?, ?), (?, 'PRIVACY', ?, ?)",
        memberId,
        agreed.terms(),
        Timestamp.from(at),
        memberId,
        agreed.privacy(),
        Timestamp.from(at));
  }

  @Override
  public void onDeparture(UUID memberId) {
    jdbc.update("DELETE FROM member_policy_consent WHERE member_id = ?", memberId);
  }
}

final class PolicyChangedException extends DomainProblemException {
  PolicyChangedException() {
    super(HttpStatus.CONFLICT, "POLICY_CHANGED");
  }
}
