package com.townpet.engagement;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Component;

/** Who likes which comment. */
@Component
class CommentLikes {
  private static final String ADD =
      "INSERT INTO engagement_comment_like (comment_id, member_id, created_at)"
          + " VALUES (:comment, :member, :now) ON CONFLICT DO NOTHING";
  private static final String TAKE_BACK =
      "DELETE FROM engagement_comment_like WHERE comment_id = :comment AND member_id = :member";

  private final NamedParameterJdbcTemplate jdbc;
  private final Clock clock;

  CommentLikes(NamedParameterJdbcTemplate jdbc, Clock clock) {
    this.jdbc = jdbc;
    this.clock = clock;
  }

  /** Comments without a like are missing from the answer. */
  Map<UUID, Like> of(Collection<UUID> commentIds, @Nullable UUID viewerMemberId) {
    Map<UUID, Like> likes = new HashMap<>();
    if (commentIds.isEmpty()) return likes;
    jdbc.query(
        "SELECT comment_id, count(*) AS total,"
            + " count(*) FILTER (WHERE member_id = CAST(:viewer AS uuid)) AS mine"
            + " FROM engagement_comment_like WHERE comment_id IN (:comments) GROUP BY comment_id",
        new MapSqlParameterSource()
            .addValue("viewer", viewerMemberId == null ? null : viewerMemberId.toString())
            .addValue("comments", commentIds),
        row -> {
          likes.put(
              row.getObject("comment_id", UUID.class),
              new Like(row.getLong("mine") > 0, row.getLong("total")));
        });
    return likes;
  }

  void set(UUID commentId, UUID memberId, boolean active) {
    MapSqlParameterSource like =
        new MapSqlParameterSource().addValue("comment", commentId).addValue("member", memberId);
    if (active) like.addValue("now", Timestamp.from(Instant.now(clock)));
    jdbc.update(active ? ADD : TAKE_BACK, like);
  }

  record Like(boolean active, long count) {
    static final Like NONE = new Like(false, 0);
  }
}
