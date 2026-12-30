package com.townpet.engagement;

import java.util.Map;
import java.util.UUID;
import org.springframework.lang.Nullable;

/**
 * The post that a comment belongs to.
 *
 * @param kind the {@link com.townpet.common.ModeratedContent#kind()} of a listing, adoption and so
 *     on; null for a publication
 */
record CommentTarget(@Nullable String kind, UUID id) {
  /** The kinds that take comments, with the start of their page's address. */
  private static final Map<String, String> PAGES =
      Map.of(
          "MARKETPLACE", "/marketplace/",
          "ADOPTION", "/adoptions/",
          "LOST_FOUND", "/lost-found/",
          "GATHERING", "/gatherings/",
          "CARE_REQUEST", "/care/",
          // Volunteering has one page for all, which opens the comments of this post.
          "VOLUNTEER", "/volunteer?comments=");

  CommentTarget {
    if (kind != null && !PAGES.containsKey(kind)) throw new CommentPublicationNotFoundException();
  }

  static CommentTarget publication(UUID id) {
    return new CommentTarget(null, id);
  }

  String path() {
    return (kind == null ? "/posts/" : PAGES.get(kind)) + id;
  }
}
