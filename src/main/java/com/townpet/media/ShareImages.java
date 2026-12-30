package com.townpet.media;

import com.townpet.common.PublicSeoImages;
import com.townpet.media.api.PostPictures;
import java.net.URI;
import java.time.Duration;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * The first picture of a post for lists and link previews. A read address of the storage works for
 * five minutes only, so pages name an address of this site, which leads to a fresh one and to
 * nothing once the post is no longer public.
 */
@Configuration(proxyBeanMethods = false)
class ShareImages implements PostPictures {
  private final MediaService media;
  private final JdbcTemplate jdbc;

  ShareImages(MediaService media, JdbcTemplate jdbc) {
    this.media = media;
    this.jdbc = jdbc;
  }

  @Override
  public Map<UUID, String> addresses(Collection<UUID> postIds) {
    List<UUID> ids = List.copyOf(Set.copyOf(postIds));
    if (ids.isEmpty()) return Map.of();
    String in = "(" + String.join(", ", Collections.nCopies(ids.size(), "?")) + ")";
    Object[] parameters = java.util.stream.Stream.concat(ids.stream(), ids.stream()).toArray();
    Map<UUID, String> found = new HashMap<>();
    jdbc.query(
        "SELECT DISTINCT publication_id, content_kind, content_id FROM upload_asset"
            + " WHERE status = 'ATTACHED' AND content_type LIKE 'image/%'"
            + " AND (publication_id IN "
            + in
            + " OR content_id IN "
            + in
            + ")",
        row -> {
          UUID publication = row.getObject("publication_id", UUID.class);
          UUID id =
              publication == null
                  ? Objects.requireNonNull(row.getObject("content_id", UUID.class))
                  : publication;
          found.put(id, address(row.getString("content_kind"), id));
        },
        parameters);
    return found;
  }

  ResponseEntity<Void> redirect(List<UploadAssetEntity> attachments) {
    return attachments.stream()
        .filter(asset -> asset.getContentType().startsWith("image/"))
        .findFirst()
        .map(
            image ->
                ResponseEntity.status(HttpStatus.FOUND)
                    .location(URI.create(media.temporaryReadUrl(image)))
                    // Shorter than the storage address lives, so that a list does not ask again
                    // for every picture each time it is opened.
                    .cacheControl(CacheControl.maxAge(Duration.ofMinutes(4)).cachePrivate())
                    .<Void>build())
        .orElseGet(() -> ResponseEntity.notFound().build());
  }

  @Bean
  PublicSeoImages publicationShareImage() {
    return new Preview("posts", this);
  }

  @Bean
  PublicSeoImages marketplaceShareImage() {
    return new Preview("marketplace", this);
  }

  @Bean
  PublicSeoImages adoptionShareImage() {
    return new Preview("adoptions", this);
  }

  @Bean
  PublicSeoImages lostFoundShareImage() {
    return new Preview("lost-found", this);
  }

  private static String address(@org.springframework.lang.Nullable String kind, UUID id) {
    return (kind == null ? "/api/v1/publications/" : "/api/v1/contents/" + kind + "/")
        + id
        + "/share-image";
  }

  /** Asked only for pages that are public. */
  private record Preview(String route, PostPictures pictures) implements PublicSeoImages {
    @Override
    public Optional<String> findPath(UUID id) {
      return Optional.ofNullable(pictures.addresses(List.of(id)).get(id));
    }
  }
}
