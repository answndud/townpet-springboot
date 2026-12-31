package com.townpet.media;

import com.townpet.common.CurrentMember;
import java.net.URI;
import java.util.List;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.lang.Nullable;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/publications/{publicationId}/attachments")
class PublicationAttachmentController {
  private final MediaService media;

  PublicationAttachmentController(MediaService media) {
    this.media = media;
  }

  @GetMapping
  List<AttachmentResponse> list(
      @CurrentMember(required = false) @Nullable UUID currentMemberId,
      @PathVariable UUID publicationId) {
    return media.attachments(publicationId, currentMemberId).stream()
        .map(
            asset ->
                AttachmentResponse.of(
                    asset,
                    // A page shows its images at once, but a document is opened whenever the reader
                    // gets to it, and a storage address lives for five minutes only.
                    asset.getContentType().startsWith("image/")
                        ? media.temporaryReadUrl(asset)
                        : "/api/v1/publications/" + publicationId + "/attachments/" + asset.getId()))
        .toList();
  }

  @GetMapping("/{assetId}")
  ResponseEntity<Void> open(
      @CurrentMember(required = false) @Nullable UUID currentMemberId,
      @PathVariable UUID publicationId,
      @PathVariable UUID assetId) {
    return media.attachments(publicationId, currentMemberId).stream()
        .filter(asset -> asset.getId().equals(assetId))
        .findFirst()
        .map(
            asset ->
                ResponseEntity.status(HttpStatus.FOUND)
                    .location(URI.create(media.temporaryReadUrl(asset)))
                    .cacheControl(CacheControl.noStore())
                    .<Void>build())
        .orElseThrow(MediaAssetNotFoundException::new);
  }

  /** The owner id and object key stay out of this public response. */
  record AttachmentResponse(UUID id, String contentType, long byteSize, String url) {
    static AttachmentResponse of(UploadAssetEntity asset, String url) {
      return new AttachmentResponse(
          asset.getId(), asset.getContentType(), asset.getByteSize(), url);
    }
  }
}
