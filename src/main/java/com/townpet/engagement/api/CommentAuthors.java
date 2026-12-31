package com.townpet.engagement.api;

import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** Which members take part in the comments of a post. */
@Component
public class CommentAuthors {
  private final JdbcTemplate jdbc;

  CommentAuthors(JdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  /** The kind is that of {@link com.townpet.common.ModeratedContent#kind()}. Latest writer first. */
  public List<UUID> membersOn(String kind, UUID id) {
    return jdbc.queryForList(
        "SELECT author_member_id FROM engagement_comment WHERE content_kind = ? AND content_id = ?"
            + " AND lifecycle = 'ACTIVE' AND author_member_id IS NOT NULL"
            + " GROUP BY author_member_id ORDER BY max(created_at) DESC",
        UUID.class,
        kind,
        id);
  }
}
