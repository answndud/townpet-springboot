package com.townpet.engagement.api;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.lang.Nullable;

/** Operator-only comment search and lifecycle changes implemented by the engagement module. */
public interface CommentModeration {
  /** {@code text} is looked for in the body and in the author's nickname. */
  List<CommentView> search(
      @Nullable String text,
      @Nullable UUID postId,
      @Nullable String authorType,
      @Nullable String lifecycle,
      @Nullable Instant createdAfter,
      @Nullable Instant createdBefore,
      int limit);

  /** Finds a comment whether it was removed or not. */
  Optional<CommentView> find(UUID commentId);

  Optional<CommentView> delete(UUID commentId);

  Optional<CommentView> restore(UUID commentId);

  /** Hides every comment this member shows now and says how many those were. */
  int hideAllBy(UUID authorMemberId);

  /** Shows the member's hidden comments again, except those a moderator hid one by one. */
  int showAllBy(UUID authorMemberId);

  boolean isActive(UUID commentId);

  /** {@code path} leads to the page the comment is on. */
  record CommentView(
      UUID id,
      @Nullable UUID publicationId,
      String path,
      @Nullable UUID parentCommentId,
      String authorType,
      @Nullable UUID authorMemberId,
      @Nullable String authorNickname,
      String lifecycle,
      String body,
      Instant createdAt,
      Instant updatedAt,
      long version) {}
}
