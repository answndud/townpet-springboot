package com.townpet.publication;

import com.townpet.publication.api.ActivePublication;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface PublicationRepository extends JpaRepository<PublicationEntity, UUID> {
  Optional<PublicationEntity> findByIdAndLifecycle(UUID id, PublicationLifecycle lifecycle);

  List<PublicationEntity> findByIdInAndLifecycle(
      Collection<UUID> ids, PublicationLifecycle lifecycle);

  boolean existsByIdAndLifecycle(UUID id, PublicationLifecycle lifecycle);

  @Query("select p.id from PublicationEntity p where p.id in :ids and p.lifecycle = :lifecycle")
  Set<UUID> findIdsByIdInAndLifecycle(
      @Param("ids") Collection<UUID> ids, @Param("lifecycle") PublicationLifecycle lifecycle);

  @Query(
      "select new com.townpet.publication.api.ActivePublication(p.id, p.authorMemberId)"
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
      value =
          "SELECT COUNT(*) FROM moderation_action WHERE target_type = 'PUBLICATION'"
              + " AND target_id = :id AND action = 'HIDE_DELETED'",
      nativeQuery = true)
  long countHidesWhileDeleted(@Param("id") UUID id);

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
