package com.townpet.catalog.api;

import java.util.Collection;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** The neighborhoods that a post can be about. */
public interface Neighborhoods {
  /** Refuses an id that is not in the catalog; a post without a neighborhood is fine. */
  void requireKnown(@Nullable UUID id);

  /** The neighborhood itself and those whose middle is within the distance of its middle. */
  Surroundings around(UUID id, int radiusMeters);

  /** The middle is unknown for a neighborhood that a moderator added. */
  record Surroundings(Set<UUID> ids, @Nullable Double latitude, @Nullable Double longitude) {}

  /** Display names by id. Empty ids are skipped. */
  Map<UUID, String> names(Collection<? extends @Nullable UUID> ids);
}
