package com.townpet.common;

import java.util.Optional;
import java.util.UUID;

/** Finds a public page's own picture for link previews. */
public interface PublicSeoImages {
  String route();

  /** An address of this site that stays valid while the page is public. */
  Optional<String> findPath(UUID id);
}
