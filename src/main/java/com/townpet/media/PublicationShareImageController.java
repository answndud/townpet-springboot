package com.townpet.media;

import com.townpet.common.PublicSeoImages;
import java.net.URI;
import java.util.Optional;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/**
 * The first picture of a post for link previews. A read address of the storage works for five
 * minutes only, so the page names this address, which leads to a fresh one each time and to
 * nothing once the post is no longer public.
 */
@RestController
class PublicationShareImageController implements PublicSeoImages {
  private final MediaService media;

  PublicationShareImageController(MediaService media) {
    this.media = media;
  }

  @Override
  public String route() {
    return "posts";
  }

  @Override
  public Optional<String> findPath(UUID id) {
    return firstImage(id).map(image -> "/api/v1/publications/" + id + "/share-image");
  }

  @GetMapping("/api/v1/publications/{publicationId}/share-image")
  ResponseEntity<Void> image(@PathVariable UUID publicationId) {
    return firstImage(publicationId)
        .map(
            image ->
                ResponseEntity.status(HttpStatus.FOUND)
                    .location(URI.create(media.temporaryReadUrl(image)))
                    .cacheControl(CacheControl.noStore())
                    .<Void>build())
        .orElseGet(() -> ResponseEntity.notFound().build());
  }

  private Optional<UploadAssetEntity> firstImage(UUID publicationId) {
    return media.attachments(publicationId, null).stream()
        .filter(asset -> asset.getContentType().startsWith("image/"))
        .findFirst();
  }
}
