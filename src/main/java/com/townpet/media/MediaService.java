package com.townpet.media;

import com.townpet.common.DomainProblemException;
import com.townpet.common.EditWindow;
import com.townpet.common.ModeratedContent;
import com.townpet.common.RequestRateLimiter;
import com.townpet.media.api.MediaOperations;
import com.townpet.member.api.MemberDirectory;
import com.townpet.publication.api.ActivePublication;
import com.townpet.publication.api.PublicationAccess;
import com.townpet.relationship.api.BlockDirectory;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class MediaService implements MediaOperations {
  /** Posts other than publications that take photos. */
  private static final Set<String> PHOTO_KINDS = Set.of("MARKETPLACE", "ADOPTION", "LOST_FOUND");

  /**
   * Where a browser sends a file. Its form keeps working for a while after the file was checked or
   * deleted, so nothing here is ever shown or backed up.
   */
  static final String INCOMING = "incoming/";

  /** Small versions for lists. The backup and restore scripts know this name. */
  private static final String THUMBNAILS = "thumbs/";

  /** As long as the form that the browser gets. */
  static final Duration UPLOAD_TIME = Duration.ofMinutes(15);

  static final int MAX_ATTACHMENTS = 5;
  static final int MAX_UPLOADS_PER_UTC_DAY = 50;
  static final long MAX_STORED_BYTES_PER_MEMBER = 100L * 1024 * 1024;
  private final UploadAssetRepository assets;
  private final PublicationAccess publications;
  private final List<ModeratedContent> contents;
  private final BlockDirectory blocks;
  private final MemberDirectory members;
  private final ObjectStoragePort storage;
  private final Clock clock;
  private final JdbcTemplate jdbc;
  private final RequestRateLimiter limiter;

  MediaService(
      UploadAssetRepository assets,
      PublicationAccess publications,
      List<ModeratedContent> contents,
      BlockDirectory blocks,
      MemberDirectory members,
      ObjectStoragePort storage,
      JdbcTemplate jdbc,
      RequestRateLimiter limiter,
      Clock clock) {
    this.assets = assets;
    this.publications = publications;
    this.contents = contents;
    this.blocks = blocks;
    this.members = members;
    this.storage = storage;
    this.jdbc = jdbc;
    this.limiter = limiter;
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
            INCOMING + ownerMemberId + "/" + UUID.randomUUID(),
            checksumSha256,
            normalizedType,
            byteSize,
            now.plus(UPLOAD_TIME),
            now));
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
    return temporaryReadUrl(asset.getObjectKey());
  }

  /** The small version, or the photo itself when it has none. */
  String temporarySmallReadUrl(UploadAssetEntity asset) {
    return temporaryReadUrl(asset.getSmallestKey());
  }

  private String temporaryReadUrl(String objectKey) {
    return storage.createReadUrl(objectKey, Instant.now(clock).plus(5, ChronoUnit.MINUTES));
  }

  /** Attachments are as visible as the publication they belong to. */
  @Transactional(readOnly = true)
  List<UploadAssetEntity> attachments(UUID publicationId, @Nullable UUID viewerMemberId) {
    UUID authorId =
        publications
            .findActive(publicationId)
            .orElseThrow(MediaPublicationNotFoundException::new)
            .authorMemberId();
    requireNoBlock(viewerMemberId, authorId);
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
    requireNoLocation(asset, stored);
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
    requireNoLocation(asset, object);
    String incomingKey = asset.getObjectKey();
    String checkedKey = "uploads/" + ownerMemberId + "/" + UUID.randomUUID();
    byte[] thumbnail = Thumbnails.of(object.content(), object.imageDimensions()).orElse(null);
    String thumbnailKey =
        thumbnail == null ? null : THUMBNAILS + ownerMemberId + "/" + UUID.randomUUID();
    try {
      // What was checked, not what is at the first address by now.
      storage.store(checkedKey, asset.getContentType(), object.content());
      if (thumbnail != null && thumbnailKey != null) {
        storage.store(thumbnailKey, Thumbnails.CONTENT_TYPE, thumbnail);
      }
      asset.finalizeUpload(checksumSha256, checkedKey, thumbnailKey, Instant.now(clock));
      UploadAssetEntity saved = assets.saveAndFlush(asset);
      storage.delete(incomingKey);
      return saved;
    } catch (RuntimeException exception) {
      storage.delete(checkedKey);
      if (thumbnailKey != null) storage.delete(thumbnailKey);
      throw exception;
    }
  }

  /** Attachments are public, so a photo must not tell where it was taken. */
  private void requireNoLocation(UploadAssetEntity asset, StoredObject object) {
    if (!object.showsLocation()) return;
    storage.delete(asset.getObjectKey());
    throw new MediaPhotoLocationException();
  }

  @Override
  @Transactional(readOnly = true)
  public CleanupReport inspectExpiredUploads(Instant now) {
    List<UploadAssetEntity> expired =
        assets.findTop500ByStatusNotAndExpiresAtBeforeOrderByExpiresAtAscIdAsc(
            MediaAssetStatus.ATTACHED, now);
    return new CleanupReport(
        expired.size(), expired.stream().mapToLong(UploadAssetEntity::getByteSize).sum(), 0, now);
  }

  @Override
  @Transactional
  public CleanupReport cleanupExpiredUploads(Instant now) {
    List<UploadAssetEntity> expired =
        assets.readTop500ByStatusNotAndExpiresAtBeforeOrderByExpiresAtAscIdAsc(
            MediaAssetStatus.ATTACHED, now);
    expired.forEach(asset -> asset.files().forEach(storage::delete));
    assets.deleteAll(expired);
    return new CleanupReport(
        expired.size(),
        expired.stream().mapToLong(UploadAssetEntity::getByteSize).sum(),
        expired.size(),
        now);
  }

  @Override
  @Transactional
  public int deleteUnfinishedUploads(Instant now) {
    // Listed first: the address of a later upload is not among these.
    List<String> files = storage.keys(INCOMING);
    List<UploadAssetEntity> expired =
        assets.readTop500ByStatusAndExpiresAtBeforeOrderByExpiresAtAscIdAsc(
            MediaAssetStatus.UPLOADING, now);
    expired.forEach(asset -> storage.delete(asset.getObjectKey()));
    assets.deleteAll(expired);
    assets.flush();
    Set<String> over = new HashSet<>(files);
    expired.forEach(asset -> over.remove(asset.getObjectKey()));
    if (!over.isEmpty()) {
      assets
          .findByStatusAndObjectKeyIn(MediaAssetStatus.UPLOADING, files)
          .forEach(asset -> over.remove(asset.getObjectKey()));
    }
    over.forEach(storage::delete);
    return expired.size() + over.size();
  }

  @Override
  @Transactional
  public int deleteAttached(Collection<UUID> postIds) {
    if (postIds.isEmpty()) return 0;
    List<UploadAssetEntity> files = assets.findByPublicationIdInOrContentIdIn(postIds, postIds);
    files.forEach(asset -> asset.files().forEach(storage::delete));
    assets.deleteAll(files);
    assets.flush();
    return files.size();
  }

  @Transactional
  UploadAssetEntity attachToPublication(UUID ownerMemberId, UUID assetId, UUID publicationId) {
    UploadAssetEntity asset = ownedAsset(ownerMemberId, assetId);
    ActivePublication post =
        publications
            .lockActive(publicationId)
            .orElseThrow(MediaPublicationNotFoundException::new);
    if (!ownerMemberId.equals(post.authorMemberId())) throw new MediaOwnershipException();
    // Taking a photo off, as with deleting the post, stays possible.
    EditWindow.requireOpen(post.createdAt(), Instant.now(clock));
    Integer attachmentCount =
        jdbc.queryForObject(
            "SELECT COUNT(*) FROM upload_asset WHERE publication_id = ? AND status = 'ATTACHED'",
            Integer.class,
            publicationId);
    if (attachmentCount != null && attachmentCount >= MAX_ATTACHMENTS) throw new MediaAttachmentLimitException();
    asset.attach(publicationId, Instant.now(clock));
    return assets.saveAndFlush(asset);
  }

  /** Photos are as visible as the listing, adoption or lost pet they belong to. */
  @Transactional(readOnly = true)
  List<UploadAssetEntity> contentAttachments(
      String kind, UUID contentId, @Nullable UUID viewerMemberId) {
    requireNoBlock(viewerMemberId, contentAuthor(kind, contentId, viewerMemberId));
    return assets.findByContentIdAndContentKindAndStatusOrderByCreatedAtAscIdAsc(
        contentId, kind, MediaAssetStatus.ATTACHED);
  }

  @Transactional
  UploadAssetEntity attachToContent(
      UUID ownerMemberId, UUID assetId, String kind, UUID contentId) {
    UploadAssetEntity asset = ownedAsset(ownerMemberId, assetId);
    if (!asset.getContentType().startsWith("image/")) throw new MediaInputNotAllowedException();
    // Only the author attaches, so holding the author's row keeps the count right.
    members.lock(ownerMemberId);
    if (!contentAuthor(kind, contentId, ownerMemberId).equals(ownerMemberId)) {
      throw new MediaOwnershipException();
    }
    if (assets.countByContentIdAndContentKindAndStatus(contentId, kind, MediaAssetStatus.ATTACHED)
        >= MAX_ATTACHMENTS) {
      throw new MediaAttachmentLimitException();
    }
    asset.attachToContent(kind, contentId, Instant.now(clock));
    return assets.saveAndFlush(asset);
  }

  /** Takes the file off its post, if it has one, and deletes it. */
  @Transactional
  void remove(UUID ownerMemberId, UUID assetId) {
    UploadAssetEntity asset = ownedAsset(ownerMemberId, assetId);
    asset.files().forEach(storage::delete);
    assets.delete(asset);
  }

  private UUID contentAuthor(String kind, UUID contentId, @Nullable UUID viewerMemberId) {
    return contents.stream()
        .filter(content -> PHOTO_KINDS.contains(kind) && content.kind().equals(kind))
        .findFirst()
        .flatMap(content -> content.findReadable(contentId, viewerMemberId))
        .orElseThrow(MediaPublicationNotFoundException::new)
        .authorMemberId();
  }

  private void requireNoBlock(@Nullable UUID viewerMemberId, @Nullable UUID authorId) {
    if (viewerMemberId != null
        && authorId != null
        && blocks.isBlocked(viewerMemberId, authorId)) {
      throw new MediaPublicationNotFoundException();
    }
  }

  private UploadAssetEntity ownedAsset(UUID ownerMemberId, UUID assetId) {
    return assets
        .findByIdAndOwnerMemberId(assetId, ownerMemberId)
        .orElseThrow(MediaAssetNotFoundException::new);
  }

  private void reserveUploadQuota(UUID ownerMemberId, long byteSize, Instant now) {
    members.lock(ownerMemberId);
    // Counted apart from the uploads, which a member can delete.
    if (!limiter.acquire(
        "media-upload",
        ownerMemberId + "|" + LocalDate.ofInstant(now, ZoneOffset.UTC),
        MAX_UPLOADS_PER_UTC_DAY,
        Duration.ofDays(1))) {
      throw new MediaQuotaExceededException("MEDIA_DAILY_LIMIT");
    }
    Long storedBytes =
        jdbc.queryForObject(
            // A deleted post can be restored, so its files stay, but they no longer count.
            "SELECT COALESCE(SUM(a.byte_size), 0) FROM upload_asset a"
                + " WHERE a.owner_member_id = ? AND a.status <> 'ABANDONED'"
                + " AND NOT EXISTS (SELECT 1 FROM publication p"
                + " WHERE p.id = a.publication_id AND p.lifecycle = 'DELETED')",
            Long.class,
            ownerMemberId);
    if (storedBytes != null && storedBytes > MAX_STORED_BYTES_PER_MEMBER - byteSize) {
      throw new MediaQuotaExceededException("MEDIA_STORAGE_LIMIT");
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

final class MediaQuotaExceededException extends DomainProblemException {
  /** The code says which of the two limits it was, so that the member knows what to do. */
  MediaQuotaExceededException(String code) {
    super(HttpStatus.TOO_MANY_REQUESTS, code);
  }
}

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

final class MediaPhotoLocationException extends DomainProblemException {
  MediaPhotoLocationException() {
    super(HttpStatus.UNPROCESSABLE_ENTITY, "MEDIA_PHOTO_LOCATION");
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
