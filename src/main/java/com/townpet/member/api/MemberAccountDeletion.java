package com.townpet.member.api;

import com.townpet.member.api.MemberDeparture.OpenActivity;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Turns a member into an anonymous author. Posts and comments stay. */
@Component
public class MemberAccountDeletion {
  /** Has a space, which sign-up does not allow, so no member can take this name. */
  static final String DELETED_NICKNAME = "탈퇴한 회원";

  private final List<MemberDeparture> modules;
  private final JdbcTemplate jdbc;

  MemberAccountDeletion(List<MemberDeparture> modules, JdbcTemplate jdbc) {
    this.modules = modules;
    this.jdbc = jdbc;
  }

  public List<OpenActivity> openActivities(UUID memberId) {
    return modules.stream().flatMap(module -> module.openActivities(memberId).stream()).toList();
  }

  @Transactional(propagation = Propagation.MANDATORY)
  public void delete(UUID memberId, Instant now) {
    modules.forEach(module -> module.onDeparture(memberId));
    jdbc.update("DELETE FROM member_pet WHERE member_id = ?", memberId);
    jdbc.update("DELETE FROM member_profile WHERE member_id = ?", memberId);
    // The email is required and unique. Replacing it also lets the person sign up again.
    jdbc.update(
        "UPDATE member_account SET email = ?, nickname = ?, deleted_at = ? WHERE id = ?",
        "deleted-" + memberId + "@deleted.invalid",
        DELETED_NICKNAME,
        Timestamp.from(now),
        memberId);
  }
}
