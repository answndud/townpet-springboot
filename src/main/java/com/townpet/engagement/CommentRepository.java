package com.townpet.engagement;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface CommentRepository extends JpaRepository<CommentEntity, UUID> {
  @Modifying(clearAutomatically = true, flushAutomatically = true)
  @Query(
      value =
          "UPDATE engagement_comment SET lifecycle = 'MODERATOR_DELETED', version = version + 1"
              + " WHERE author_member_id = :author AND lifecycle = 'ACTIVE'",
      nativeQuery = true)
  int hideAllBy(@Param("author") UUID author);

  /** A comment that was hidden on its own has a record of its own. */
  @Modifying(clearAutomatically = true, flushAutomatically = true)
  @Query(
      value =
          "UPDATE engagement_comment SET lifecycle = 'ACTIVE', version = version + 1"
              + " WHERE author_member_id = :author AND lifecycle = 'MODERATOR_DELETED'"
              + " AND COALESCE((SELECT m.action FROM moderation_action m"
              + " WHERE m.target_type = 'COMMENT' AND m.target_id = engagement_comment.id"
              + " AND m.action IN ('COMMENT_DELETED', 'COMMENT_RESTORED')"
              + " ORDER BY m.created_at DESC LIMIT 1), '') <> 'COMMENT_DELETED'",
      nativeQuery = true)
  int showAllHiddenTogether(@Param("author") UUID author);

  @Query(
      "select c from CommentEntity c where c.publicationId = :publicationId"
          + " and c.lifecycle = :lifecycle"
          + " and (c.authorMemberId is null or c.authorMemberId not in :hidden)"
          + " order by c.createdAt asc, c.id asc")
  List<CommentEntity> findFirstPage(
      @Param("publicationId") UUID publicationId,
      @Param("lifecycle") CommentLifecycle lifecycle,
      @Param("hidden") Collection<UUID> hidden,
      Pageable page);

  @Query(
      "select c from CommentEntity c where c.publicationId = :publicationId"
          + " and c.lifecycle = :lifecycle"
          + " and (c.authorMemberId is null or c.authorMemberId not in :hidden)"
          + " and (c.createdAt > :createdAt or (c.createdAt = :createdAt and c.id > :id))"
          + " order by c.createdAt asc, c.id asc")
  List<CommentEntity> findPageAfter(
      @Param("publicationId") UUID publicationId,
      @Param("lifecycle") CommentLifecycle lifecycle,
      @Param("hidden") Collection<UUID> hidden,
      @Param("createdAt") Instant createdAt,
      @Param("id") UUID id,
      Pageable page);

  @Query(
      "select c from CommentEntity c where c.contentId = :contentId and c.contentKind = :kind"
          + " and c.lifecycle = :lifecycle"
          + " and (c.authorMemberId is null or c.authorMemberId not in :hidden)"
          + " order by c.createdAt asc, c.id asc")
  List<CommentEntity> findFirstContentPage(
      @Param("kind") String kind,
      @Param("contentId") UUID contentId,
      @Param("lifecycle") CommentLifecycle lifecycle,
      @Param("hidden") Collection<UUID> hidden,
      Pageable page);

  @Query(
      "select c from CommentEntity c where c.contentId = :contentId and c.contentKind = :kind"
          + " and c.lifecycle = :lifecycle"
          + " and (c.authorMemberId is null or c.authorMemberId not in :hidden)"
          + " and (c.createdAt > :createdAt or (c.createdAt = :createdAt and c.id > :id))"
          + " order by c.createdAt asc, c.id asc")
  List<CommentEntity> findContentPageAfter(
      @Param("kind") String kind,
      @Param("contentId") UUID contentId,
      @Param("lifecycle") CommentLifecycle lifecycle,
      @Param("hidden") Collection<UUID> hidden,
      @Param("createdAt") Instant createdAt,
      @Param("id") UUID id,
      Pageable page);

  Optional<CommentEntity> findByIdAndLifecycle(UUID id, CommentLifecycle lifecycle);

  List<CommentEntity> findTop100ByAuthorMemberIdAndLifecycleOrderByCreatedAtDescIdDesc(
      UUID authorMemberId, CommentLifecycle lifecycle);
}
