package com.townpet.catalog.api;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** The neighborhoods that a post can be about. */
public interface Neighborhoods {
  /** Refuses an id that is not in the catalog; a post without a neighborhood is fine. */
  void requireKnown(@Nullable UUID id);

  /** Display names by id. Empty ids are skipped. */
  Map<UUID, String> names(Collection<? extends @Nullable UUID> ids);
}
