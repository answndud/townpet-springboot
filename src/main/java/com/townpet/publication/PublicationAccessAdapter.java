package com.townpet.publication;

import com.townpet.catalog.api.AnimalCommunityTagger;
import com.townpet.publication.api.ActivePublication;
import com.townpet.publication.api.PublicationAccess;
import com.townpet.publication.api.PublicationView;
import com.townpet.relationship.api.BlockDirectory;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
class PublicationAccessAdapter implements PublicationAccess {
  private final PublicationRepository publications;
  private final BlockDirectory blocks;
  private final AnimalCommunityTagger communityTags;

  PublicationAccessAdapter(
      PublicationRepository publications,
      BlockDirectory blocks,
      AnimalCommunityTagger communityTags) {
    this.publications = publications;
    this.blocks = blocks;
    this.communityTags = communityTags;
  }

  @Override
  @Transactional(readOnly = true)
  public boolean existsActive(UUID publicationId) {
    return publications.existsByIdAndLifecycle(publicationId, PublicationLifecycle.ACTIVE);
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
    return publications.findAccessById(publicationId, PublicationLifecycle.ACTIVE);
  }

  @Override
  @Transactional(readOnly = true)
  public List<PublicationView> findVisible(Collection<UUID> publicationIds, UUID viewerMemberId) {
    if (publicationIds.isEmpty()) return List.of();
    Set<UUID> blockedAuthorIds = blocks.blockedAuthorIds(viewerMemberId);
    Map<UUID, PublicationEntity> visible =
        publications.findByIdInAndLifecycle(publicationIds, PublicationLifecycle.ACTIVE).stream()
            .filter(
                publication ->
                    publication.getAuthorMemberId() == null
                        || !blockedAuthorIds.contains(publication.getAuthorMemberId()))
            .collect(Collectors.toMap(PublicationEntity::getId, Function.identity()));
    Map<UUID, List<String>> tags = communityTags.findAll("PUBLICATION", visible.keySet());
    return publicationIds.stream()
        .map(visible::get)
        .filter(Objects::nonNull)
        .map(
            publication ->
                toView(publication, tags.getOrDefault(publication.getId(), List.of())))
        .toList();
  }

  private static PublicationView toView(
      PublicationEntity publication, List<String> animalCommunityCodes) {
    return new PublicationView(
        publication.getId(),
        publication.getType().name(),
        publication.getAuthorMemberId(),
        publication.getAnimalInterestCode(),
        animalCommunityCodes,
        publication.getTitle(),
        publication.getBody(),
        publication.getLifecycle().name(),
        publication.getCreatedAt(),
        publication.getUpdatedAt(),
        publication.getVersion());
  }
}
