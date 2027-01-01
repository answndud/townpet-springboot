package com.townpet.discovery;

import com.townpet.common.CurrentMember;
import com.townpet.member.api.MemberDirectory;
import com.townpet.relationship.api.BlockDirectory;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** The trades, adoptions and gatherings on a member's profile: those anyone can still open. */
@RestController
class PublicMemberPostsController {
  private static final String POSTS =
      """
      SELECT * FROM (
        SELECT id, 'MARKETPLACE' AS kind, title, status, created_at, '/marketplace/' || id AS target_path
          FROM market_listing
          WHERE owner_member_id = ? AND hidden_at IS NULL AND status IN ('AVAILABLE', 'RESERVED')
        UNION ALL SELECT id, 'ADOPTION', title, status, created_at, '/adoptions/' || id
          FROM adoption_listing WHERE publisher_member_id = ? AND hidden_at IS NULL
        UNION ALL SELECT g.id, 'GATHERING', g.title, :gathering, g.created_at, '/gatherings/' || g.id
          FROM gathering g WHERE g.host_member_id = ? AND g.hidden_at IS NULL AND g.status = 'ACTIVE'
      ) posts ORDER BY created_at DESC, id DESC LIMIT 100
      """
          .replace(":gathering", MyActivityController.GATHERING_STATUS);

  private final JdbcTemplate jdbc;
  private final MemberDirectory members;
  private final BlockDirectory blocks;

  PublicMemberPostsController(JdbcTemplate jdbc, MemberDirectory members, BlockDirectory blocks) {
    this.jdbc = jdbc;
    this.members = members;
    this.blocks = blocks;
  }

  @GetMapping("/api/v1/members/{memberId}/activity")
  List<MyActivityController.Item> list(@CurrentMember UUID viewer, @PathVariable UUID memberId) {
    if (!members.exists(memberId) || blocks.isBlocked(viewer, memberId)) {
      throw new ResponseStatusException(HttpStatus.NOT_FOUND);
    }
    if (!members.isPublicPosts(memberId)) return List.of();
    return jdbc.query(POSTS, MyActivityController::item, memberId, memberId, memberId);
  }
}
