package com.townpet.publication.api;

import java.util.Optional;
import java.util.UUID;
import org.springframework.lang.Nullable;

public interface PublicationModeration {
  int setAuthorContentVisibility(UUID authorMemberId, boolean visible);

  /** Finds a post whether it is public or not. */
  Optional<PostView> find(UUID publicationId);

  /** {@code authorMemberId} is null for a guest's post. */
  record PostView(
      UUID id, @Nullable UUID authorMemberId, String title, String body, boolean visible) {}
}
