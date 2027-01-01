package com.townpet.media;

import jakarta.persistence.LockModeType;
import jakarta.persistence.QueryHint;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.QueryHints;

interface UploadAssetRepository extends JpaRepository<UploadAssetEntity, UUID> {
  Optional<UploadAssetEntity> findByIdAndOwnerMemberId(UUID id, UUID ownerMemberId);

  java.util.List<UploadAssetEntity> findByPublicationIdAndStatusOrderByCreatedAtAscIdAsc(
      UUID publicationId, MediaAssetStatus status);

  java.util.List<UploadAssetEntity>
      findByContentIdAndContentKindAndStatusOrderByCreatedAtAscIdAsc(
          UUID contentId, String contentKind, MediaAssetStatus status);

  java.util.List<UploadAssetEntity> findByPublicationIdInOrContentIdIn(
      java.util.Collection<UUID> publicationIds, java.util.Collection<UUID> contentIds);

  int countByContentIdAndContentKindAndStatus(
      UUID contentId, String contentKind, MediaAssetStatus status);

  java.util.List<UploadAssetEntity> findByOwnerMemberIdAndStatusNot(
      UUID ownerMemberId, MediaAssetStatus status);

  java.util.List<UploadAssetEntity>
      findTop500ByStatusNotAndExpiresAtBeforeOrderByExpiresAtAscIdAsc(
          MediaAssetStatus status, Instant expiresAt);

  java.util.List<UploadAssetEntity> findByStatusAndObjectKeyIn(
      MediaAssetStatus status, java.util.Collection<String> objectKeys);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @QueryHints(@QueryHint(name = "jakarta.persistence.lock.timeout", value = "-2"))
  java.util.List<UploadAssetEntity> readTop500ByStatusAndExpiresAtBeforeOrderByExpiresAtAscIdAsc(
      MediaAssetStatus status, Instant expiresAt);

  /** As above for deleting them, and without those that someone is attaching at this moment. */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @QueryHints(@QueryHint(name = "jakarta.persistence.lock.timeout", value = "-2"))
  java.util.List<UploadAssetEntity>
      readTop500ByStatusNotAndExpiresAtBeforeOrderByExpiresAtAscIdAsc(
          MediaAssetStatus status, Instant expiresAt);
}
