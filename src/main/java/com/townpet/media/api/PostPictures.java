package com.townpet.media.api;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;

/** The picture that stands for a post in a list. */
public interface PostPictures {
  /**
   * Finds which posts, of any kind, have a picture, using at most one query. The address is one of
   * this site and shows the first picture for as long as the post is public.
   */
  Map<UUID, String> addresses(Collection<UUID> postIds);
}
