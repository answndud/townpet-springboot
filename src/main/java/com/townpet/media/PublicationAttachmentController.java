package com.townpet.media;

import com.townpet.common.CurrentMember;
import java.util.List;
import java.util.UUID;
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
                new AttachmentResponse(
                    asset.getId(),
                    asset.getContentType(),
                    asset.getByteSize(),
                    media.temporaryReadUrl(asset)))
        .toList();
  }

  /** The owner id and object key stay out of this public response. */
  record AttachmentResponse(UUID id, String contentType, long byteSize, String url) {}
}
