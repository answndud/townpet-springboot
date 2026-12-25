package com.townpet.publication;

import com.townpet.publication.api.ActivePublication;
import com.townpet.publication.api.PublicationAccess;
import java.util.Collection;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
class PublicationAccessAdapter implements PublicationAccess {
  private final PublicationRepository publications;

  PublicationAccessAdapter(PublicationRepository publications) {
    this.publications = publications;
  }

  @Override
  @Transactional(readOnly = true)
  public Set<UUID> findActiveIds(Collection<UUID> publicationIds) {
    Set<UUID> distinctIds = Set.copyOf(publicationIds);
    if (distinctIds.isEmpty()) return Set.of();
    return publications.findIdsByIdInAndLifecycle(distinctIds, PublicationLifecycle.ACTIVE);
  }

  @Override
  @Transactional(readOnly = true)
  public Optional<ActivePublication> findActive(UUID publicationId) {
    return publications
        .findByIdAndLifecycle(publicationId, PublicationLifecycle.ACTIVE)
        .map(
            publication ->
                new ActivePublication(publication.getId(), publication.getAuthorMemberId()));
  }
}
