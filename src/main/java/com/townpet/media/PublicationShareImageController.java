package com.townpet.media;

import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.lang.Nullable;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
class PublicationShareImageController {
  private final MediaService media;
  private final ShareImages images;

  PublicationShareImageController(MediaService media, ShareImages images) {
    this.media = media;
    this.images = images;
  }

  @GetMapping("/api/v1/publications/{publicationId}/share-image")
  ResponseEntity<Void> image(
      @PathVariable UUID publicationId, @RequestParam(required = false) @Nullable String size) {
    return images.redirect(media.attachments(publicationId, null), size);
  }
}
