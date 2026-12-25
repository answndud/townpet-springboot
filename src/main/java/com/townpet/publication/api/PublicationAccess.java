package com.townpet.publication.api;

import java.util.Collection;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** Read-only publication visibility contract for interaction modules. */
public interface PublicationAccess {
  /** Returns which of the given publications are active, using at most one query. */
  Set<UUID> findActiveIds(Collection<UUID> publicationIds);

  /** Finds an active publication, whether it was written by a member or a guest. */
  Optional<ActivePublication> findActive(UUID publicationId);
}
