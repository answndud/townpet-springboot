package com.townpet.media;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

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

  java.util.List<UploadAssetEntity> findTop500ByStatusAndExpiresAtBeforeOrderByExpiresAtAscIdAsc(
      MediaAssetStatus status, Instant expiresAt);
}
