package com.townpet.media;

import com.townpet.common.CurrentMember;
import com.townpet.media.PublicationAttachmentController.AttachmentResponse;
import java.util.List;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.lang.Nullable;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Photos of listings, adoptions and lost pets. */
@RestController
@RequestMapping("/api/v1/contents/{kind}/{contentId}")
class ContentPhotoController {
  private final MediaService media;
  private final ShareImages images;

  ContentPhotoController(MediaService media, ShareImages images) {
    this.media = media;
    this.images = images;
  }

  @GetMapping("/attachments")
  List<AttachmentResponse> list(
      @CurrentMember(required = false) @Nullable UUID currentMemberId,
      @PathVariable String kind,
      @PathVariable UUID contentId) {
    return media.contentAttachments(kind, contentId, currentMemberId).stream()
        .map(asset -> AttachmentResponse.of(asset, media.temporaryReadUrl(asset)))
        .toList();
  }

  @GetMapping("/share-image")
  ResponseEntity<Void> image(
      @PathVariable String kind,
      @PathVariable UUID contentId,
      @RequestParam(required = false) @Nullable String size) {
    return images.redirect(media.contentAttachments(kind, contentId, null), size);
  }
}
