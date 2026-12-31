package com.townpet.publication.api;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** Read-only publication visibility contract for interaction modules. */
public interface PublicationAccess {
  boolean existsActive(UUID publicationId);

  /** Returns which of the given publications are active, using at most one query. */
  Set<UUID> findActiveIds(Collection<UUID> publicationIds);

  /** The titles of those publications the viewer may read, by id. */
  Map<UUID, String> findVisibleTitles(Collection<UUID> publicationIds, UUID viewerMemberId);

  /** Finds an active publication, whether it was written by a member or a guest. */
  Optional<ActivePublication> findActive(UUID publicationId);

  /** As {@link #findActive}, and keeps others from changing it until the transaction ends. */
  Optional<ActivePublication> lockActive(UUID publicationId);

  /**
   * Finds the publications the viewer may read, in the order of the given ids. Publications that
   * are not active, or whose member author the viewer has blocked, are left out.
   */
  List<PublicationView> findVisible(Collection<UUID> publicationIds, UUID viewerMemberId);
}
