package com.townpet.relationship;

import com.townpet.member.api.MemberDeparture;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** Removes the follows on both sides and the blocks the member made. */
@Component
class RelationshipDeparture implements MemberDeparture {
  private final JdbcTemplate jdbc;

  RelationshipDeparture(JdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  /** Blocks against the member stay: the posts stay too, and the blocker must not see them again. */
  @Override
  public void onDeparture(UUID memberId) {
    jdbc.update(
        "DELETE FROM relationship_follow WHERE follower_member_id = ? OR followed_member_id = ?",
        memberId,
        memberId);
    jdbc.update("DELETE FROM relationship_block WHERE blocker_member_id = ?", memberId);
  }
}
