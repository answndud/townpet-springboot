package com.townpet.publication;

import com.townpet.publication.api.ActivePublication;
import jakarta.persistence.LockModeType;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface PublicationRepository extends JpaRepository<PublicationEntity, UUID> {
  Optional<PublicationEntity> findByIdAndLifecycle(UUID id, PublicationLifecycle lifecycle);

  List<PublicationEntity> findByIdInAndLifecycle(
      Collection<UUID> ids, PublicationLifecycle lifecycle);

  boolean existsByIdAndLifecycle(UUID id, PublicationLifecycle lifecycle);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select p from PublicationEntity p where p.id = :id")
  Optional<PublicationEntity> findLockedById(@Param("id") UUID id);

  @Query("select p.id from PublicationEntity p where p.id in :ids and p.lifecycle = :lifecycle")
  Set<UUID> findIdsByIdInAndLifecycle(
      @Param("ids") Collection<UUID> ids, @Param("lifecycle") PublicationLifecycle lifecycle);

  @Query(
      "select new com.townpet.publication.api.ActivePublication(p.id, p.authorMemberId, p.title, p.createdAt)"
          + " from PublicationEntity p where p.id = :id and p.lifecycle = :lifecycle")
  Optional<ActivePublication> findAccessById(
      @Param("id") UUID id, @Param("lifecycle") PublicationLifecycle lifecycle);

  @Query(
      "select p from PublicationEntity p where p.authorMemberId = :authorMemberId"
          + " and p.lifecycle = :lifecycle order by p.createdAt desc, p.id desc")
  List<PublicationEntity> findAuthorPage(
      @Param("authorMemberId") UUID authorMemberId,
      @Param("lifecycle") PublicationLifecycle lifecycle,
      Pageable page);

  @Query(
      "select p from PublicationEntity p where p.authorMemberId = :authorMemberId"
          + " and p.lifecycle = :lifecycle"
          + " and (p.createdAt < :createdAt or (p.createdAt = :createdAt and p.id < :id))"
          + " order by p.createdAt desc, p.id desc")
  List<PublicationEntity> findAuthorPageBefore(
      @Param("authorMemberId") UUID authorMemberId,
      @Param("lifecycle") PublicationLifecycle lifecycle,
      @Param("createdAt") Instant createdAt,
      @Param("id") UUID id,
      Pageable page);

  @Query(
      """
      select p from PublicationEntity p
      where p.authorMemberId = :authorMemberId and p.lifecycle = :lifecycle
        and (p.createdAt < :createdAt or (p.createdAt = :createdAt and p.id < :id))
        and ((:inTitle = true and lower(p.title) like :pattern escape '\\')
          or (:inBody = true and lower(p.body) like :pattern escape '\\'))
      order by p.createdAt desc, p.id desc
      """)
  List<PublicationEntity> searchAuthorPageBefore(
      @Param("authorMemberId") UUID authorMemberId,
      @Param("lifecycle") PublicationLifecycle lifecycle,
      @Param("createdAt") Instant createdAt,
      @Param("id") UUID id,
      @Param("pattern") String pattern,
      @Param("inTitle") boolean inTitle,
      @Param("inBody") boolean inBody,
      Pageable page);

  @Query(
      value =
          "SELECT COUNT(*) FROM moderation_action WHERE target_type = 'PUBLICATION'"
              + " AND target_id = :id AND action = 'HIDE_DELETED'",
      nativeQuery = true)
  long countHidesWhileDeleted(@Param("id") UUID id);

  /** The last bulk action on the author's posts since the given time, if any. */
  @Query(
      value =
          "SELECT action FROM moderation_action WHERE target_type = 'MEMBER'"
              + " AND target_id = :authorMemberId AND created_at >= :since"
              + " AND action IN ('HIDE_CONTENT', 'RESTORE_CONTENT')"
              + " ORDER BY created_at DESC LIMIT 1",
      nativeQuery = true)
  Optional<String> findLastBulkAction(
      @Param("authorMemberId") UUID authorMemberId, @Param("since") Timestamp since);

  /** Makes the author's hidden posts visible, except those a moderator hid one by one. */
  @Modifying(clearAutomatically = true, flushAutomatically = true)
  @Query(
      value =
          "UPDATE publication SET lifecycle = 'ACTIVE', updated_at = :changedAt,"
              + " version = version + 1"
              + " WHERE author_member_id = :authorMemberId AND lifecycle = 'HIDDEN'"
              + " AND COALESCE((SELECT m.action FROM moderation_action m"
              + " WHERE m.target_type = 'PUBLICATION' AND m.target_id = publication.id"
              + " AND m.action IN ('HIDE', 'MAKE_VISIBLE')"
              + " ORDER BY m.created_at DESC LIMIT 1), '') <> 'HIDE'",
      nativeQuery = true)
  int restoreBulkHiddenByAuthor(
      @Param("authorMemberId") UUID authorMemberId, @Param("changedAt") Timestamp changedAt);

  @Modifying(clearAutomatically = true, flushAutomatically = true)
  @Query(
      "update PublicationEntity p set p.lifecycle = :toLifecycle, p.updatedAt = :changedAt, p.version = p.version + 1 "
          + "where p.authorMemberId = :authorMemberId and p.lifecycle = :fromLifecycle")
  int updateLifecycleByAuthor(
      @Param("authorMemberId") UUID authorMemberId,
      @Param("fromLifecycle") PublicationLifecycle fromLifecycle,
      @Param("toLifecycle") PublicationLifecycle toLifecycle,
      @Param("changedAt") Instant changedAt);
}
