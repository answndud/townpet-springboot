package com.townpet.media;

import com.townpet.common.DomainProblemException;
import com.townpet.media.api.MediaOperations;
import com.townpet.publication.api.PublicationAccess;
import com.townpet.relationship.api.BlockDirectory;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class MediaService implements MediaOperations {
  static final int MAX_UPLOADS_PER_UTC_DAY = 50;
  static final long MAX_STORED_BYTES_PER_MEMBER = 100L * 1024 * 1024;
  private final UploadAssetRepository assets;
  private final PublicationAccess publications;
  private final BlockDirectory blocks;
  private final ObjectStoragePort storage;
  private final Clock clock;
  private final JdbcTemplate jdbc;

  MediaService(
      UploadAssetRepository assets,
      PublicationAccess publications,
      BlockDirectory blocks,
      ObjectStoragePort storage,
      JdbcTemplate jdbc,
      Clock clock) {
    this.assets = assets;
    this.publications = publications;
    this.blocks = blocks;
    this.storage = storage;
    this.jdbc = jdbc;
    this.clock = clock;
  }

  @Transactional
  UploadAssetEntity create(
      UUID ownerMemberId, String checksumSha256, String contentType, long byteSize) {
    String normalizedType = contentType.trim().toLowerCase(java.util.Locale.ROOT);
    if (!java.util.Set.of("image/jpeg", "image/png", "image/gif", "application/pdf")
            .contains(normalizedType)
        || byteSize < 1
        || byteSize > 10 * 1024 * 1024) {
      throw new MediaInputNotAllowedException();
    }
    reserveUploadQuota(ownerMemberId, byteSize, Instant.now(clock));
    Instant now = Instant.now(clock);
    return assets.save(
        new UploadAssetEntity(
            ownerMemberId,
            "uploads/" + ownerMemberId + "/" + UUID.randomUUID(),
            checksumSha256,
            normalizedType,
            byteSize,
            now.plus(1, ChronoUnit.HOURS), Instant.now(clock)));
  }

  String uploadUrl(UploadAssetEntity asset) {
    return storage.createUploadUrl(
        asset.getObjectKey(), asset.getContentType(), asset.getByteSize(), asset.getExpiresAt());
  }

  java.util.Map<String, String> uploadFields(UploadAssetEntity asset) {
    return storage.createUploadFields(
        asset.getObjectKey(), asset.getContentType(), asset.getByteSize(), asset.getExpiresAt());
  }

  @Transactional(readOnly = true)
  String readUrl(UUID ownerMemberId, UUID assetId) {
    UploadAssetEntity asset = ownedAsset(ownerMemberId, assetId);
    if (asset.getStatus() != MediaAssetStatus.ATTACHED) {
      throw new MediaAssetStateException();
    }
    return temporaryReadUrl(asset);
  }

  String temporaryReadUrl(UploadAssetEntity asset) {
    return storage.createReadUrl(
        asset.getObjectKey(), Instant.now(clock).plus(5, ChronoUnit.MINUTES));
  }

  /** Attachments are as visible as the publication they belong to. */
  @Transactional(readOnly = true)
  List<UploadAssetEntity> attachments(UUID publicationId, @Nullable UUID viewerMemberId) {
    UUID authorId =
        publications
            .findActive(publicationId)
            .orElseThrow(MediaPublicationNotFoundException::new)
            .authorMemberId();
    if (viewerMemberId != null
        && authorId != null
        && blocks.isBlocked(viewerMemberId, authorId)) {
      throw new MediaPublicationNotFoundException();
    }
    return assets.findByPublicationIdAndStatusOrderByCreatedAtAscIdAsc(
        publicationId, MediaAssetStatus.ATTACHED);
  }

  @Transactional
  UploadAssetEntity uploadContent(
      UUID ownerMemberId, UUID assetId, String contentType, byte[] content) {
    UploadAssetEntity asset = ownedAsset(ownerMemberId, assetId);
    if (asset.getStatus() != MediaAssetStatus.UPLOADING
        || !asset.getExpiresAt().isAfter(Instant.now(clock))) {
      throw new MediaAssetStateException();
    }
    if (!asset.getContentType().equalsIgnoreCase(contentType)
        || asset.getByteSize() != content.length) {
      throw new MediaObjectMismatchException();
    }
    if (content.length > 10 * 1024 * 1024) {
      throw new MediaUploadTooLargeException();
    }
    if (contentType.toLowerCase(java.util.Locale.ROOT).startsWith("image/")) {
      if (MediaImageDimensions.inspect(contentType, content).isEmpty()) {
        throw new MediaObjectMismatchException();
      }
    }
    storage.store(asset.getObjectKey(), contentType, content);
    StoredObject stored =
        storage.inspect(asset.getObjectKey()).orElseThrow(MediaObjectNotFoundException::new);
    if (!stored.checksumSha256().equalsIgnoreCase(asset.getChecksumSha256())
        || !stored.detectedContentType().equals(asset.getContentType())) {
      storage.delete(asset.getObjectKey());
      throw new MediaObjectMismatchException();
    }
    return asset;
  }

  @Transactional
  UploadAssetEntity finalizeUpload(UUID ownerMemberId, UUID assetId, String checksumSha256) {
    UploadAssetEntity asset = ownedAsset(ownerMemberId, assetId);
    if (asset.getStatus() != MediaAssetStatus.UPLOADING
        || !asset.getExpiresAt().isAfter(Instant.now(clock))) {
      throw new MediaAssetStateException();
    }
    StoredObject object =
        storage.inspect(asset.getObjectKey()).orElseThrow(MediaObjectNotFoundException::new);
    if (!object.contentType().equals(asset.getContentType())
        || object.byteSize() != asset.getByteSize()
        || !object.checksumSha256().equalsIgnoreCase(asset.getChecksumSha256())
        || !object.checksumSha256().equalsIgnoreCase(checksumSha256)
        || !object.detectedContentType().equals(asset.getContentType())) {
      storage.delete(asset.getObjectKey());
      throw new MediaObjectMismatchException();
    }
    if (asset.getContentType().startsWith("image/") && object.imageDimensions() == null) {
      storage.delete(asset.getObjectKey());
      throw new MediaObjectMismatchException();
    }
    asset.finalizeUpload(checksumSha256, Instant.now(clock));
    return assets.saveAndFlush(asset);
  }

  @Override
  @Transactional(readOnly = true)
  public CleanupReport inspectExpiredUploads(Instant now) {
    List<UploadAssetEntity> expired =
        assets.findTop500ByStatusAndExpiresAtBeforeOrderByExpiresAtAscIdAsc(
            MediaAssetStatus.UPLOADING, now);
    return new CleanupReport(
        expired.size(), expired.stream().mapToLong(UploadAssetEntity::getByteSize).sum(), 0, now);
  }

  @Override
  @Transactional
  public CleanupReport cleanupExpiredUploads(Instant now) {
    List<UploadAssetEntity> expired =
        assets.findTop500ByStatusAndExpiresAtBeforeOrderByExpiresAtAscIdAsc(
            MediaAssetStatus.UPLOADING, now);
    expired.forEach(asset -> storage.delete(asset.getObjectKey()));
    assets.deleteAll(expired);
    return new CleanupReport(
        expired.size(),
        expired.stream().mapToLong(UploadAssetEntity::getByteSize).sum(),
        expired.size(),
        now);
  }

  @Transactional
  UploadAssetEntity attachToPublication(UUID ownerMemberId, UUID assetId, UUID publicationId) {
    UploadAssetEntity asset = ownedAsset(ownerMemberId, assetId);
    UUID authorId =
        publications
            .findActive(publicationId)
            .orElseThrow(MediaPublicationNotFoundException::new)
            .authorMemberId();
    if (authorId == null || !authorId.equals(ownerMemberId)) throw new MediaOwnershipException();
    jdbc.queryForObject(
        "SELECT id FROM publication WHERE id = ? FOR UPDATE", UUID.class, publicationId);
    Integer attachmentCount =
        jdbc.queryForObject(
            "SELECT COUNT(*) FROM upload_asset WHERE publication_id = ? AND status = 'ATTACHED'",
            Integer.class,
            publicationId);
    if (attachmentCount != null && attachmentCount >= 5) throw new MediaAttachmentLimitException();
    asset.attach(publicationId, Instant.now(clock));
    return assets.saveAndFlush(asset);
  }

  private UploadAssetEntity ownedAsset(UUID ownerMemberId, UUID assetId) {
    return assets
        .findByIdAndOwnerMemberId(assetId, ownerMemberId)
        .orElseThrow(MediaAssetNotFoundException::new);
  }

  private void reserveUploadQuota(UUID ownerMemberId, long byteSize, Instant now) {
    jdbc.queryForObject(
        "SELECT id FROM member_account WHERE id = ? FOR UPDATE", UUID.class, ownerMemberId);
    Instant dayStart =
        LocalDate.ofInstant(now, ZoneOffset.UTC).atStartOfDay().toInstant(ZoneOffset.UTC);
    Integer uploadsToday =
        jdbc.queryForObject(
            "SELECT COUNT(*) FROM upload_asset WHERE owner_member_id = ? AND created_at >= ?",
            Integer.class,
            ownerMemberId,
            Timestamp.from(dayStart));
    Long storedBytes =
        jdbc.queryForObject(
            "SELECT COALESCE(SUM(byte_size), 0) FROM upload_asset "
                + "WHERE owner_member_id = ? AND status <> 'ABANDONED'",
            Long.class,
            ownerMemberId);
    if (uploadsToday != null && uploadsToday >= MAX_UPLOADS_PER_UTC_DAY) {
      throw new MediaQuotaExceededException();
    }
    if (storedBytes != null && storedBytes > MAX_STORED_BYTES_PER_MEMBER - byteSize) {
      throw new MediaQuotaExceededException();
    }
  }
}

final class MediaAssetNotFoundException extends DomainProblemException {
  MediaAssetNotFoundException() {
    super(HttpStatus.NOT_FOUND, "MEDIA_ASSET_NOT_FOUND");
  }
}

final class MediaInputNotAllowedException extends DomainProblemException {
  MediaInputNotAllowedException() {
    super(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "MEDIA_INPUT_NOT_ALLOWED");
  }
}

final class MediaUploadTooLargeException extends DomainProblemException {
  MediaUploadTooLargeException() {
    super(HttpStatus.PAYLOAD_TOO_LARGE, "MEDIA_UPLOAD_TOO_LARGE");
  }
}

final class MediaQuotaExceededException extends RuntimeException {}

final class MediaAttachmentLimitException extends DomainProblemException {
  MediaAttachmentLimitException() {
    super(HttpStatus.CONFLICT, "MEDIA_ATTACHMENT_LIMIT");
  }
}

final class MediaAssetStateException extends DomainProblemException {
  MediaAssetStateException() {
    super(HttpStatus.CONFLICT, "MEDIA_ASSET_STATE");
  }
}

final class MediaObjectNotFoundException extends DomainProblemException {
  MediaObjectNotFoundException() {
    super(HttpStatus.CONFLICT, "MEDIA_OBJECT_NOT_FOUND");
  }
}

final class MediaObjectMismatchException extends DomainProblemException {
  MediaObjectMismatchException() {
    super(HttpStatus.UNPROCESSABLE_ENTITY, "MEDIA_OBJECT_MISMATCH");
  }
}

final class MediaPublicationNotFoundException extends DomainProblemException {
  MediaPublicationNotFoundException() {
    super(HttpStatus.NOT_FOUND, "MEDIA_PUBLICATION_NOT_FOUND");
  }
}

final class MediaOwnershipException extends DomainProblemException {
  MediaOwnershipException() {
    super(HttpStatus.FORBIDDEN, "MEDIA_OWNERSHIP");
  }
}
