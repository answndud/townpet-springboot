package com.townpet.publication;

import com.townpet.catalog.api.AnimalCommunityTagger;
import com.townpet.member.api.MemberDirectory;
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
import java.util.stream.Stream;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
class PublicationAccessAdapter implements PublicationAccess {
  private final PublicationRepository publications;
  private final BlockDirectory blocks;
  private final AnimalCommunityTagger communityTags;
  private final MemberDirectory members;

  PublicationAccessAdapter(
      PublicationRepository publications,
      BlockDirectory blocks,
      AnimalCommunityTagger communityTags,
      MemberDirectory members) {
    this.publications = publications;
    this.blocks = blocks;
    this.communityTags = communityTags;
    this.members = members;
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
  public Map<UUID, String> findVisibleTitles(
      Collection<UUID> publicationIds, UUID viewerMemberId) {
    Set<UUID> blocked = blocks.blockedMemberIds(viewerMemberId);
    if (publicationIds.isEmpty()) return Map.of();
    return publications.findByIdInAndLifecycle(publicationIds, PublicationLifecycle.ACTIVE).stream()
        .filter(
            publication ->
                publication.getAuthorMemberId() == null
                    || !blocked.contains(publication.getAuthorMemberId()))
        .collect(Collectors.toMap(PublicationEntity::getId, PublicationEntity::getTitle));
  }

  @Override
  @Transactional(readOnly = true)
  public Optional<ActivePublication> findActive(UUID publicationId) {
    return publications.findAccessById(publicationId, PublicationLifecycle.ACTIVE);
  }

  @Override
  @Transactional
  public Optional<ActivePublication> lockActive(UUID publicationId) {
    return publications
        .findLockedById(publicationId)
        .filter(publication -> publication.getLifecycle() == PublicationLifecycle.ACTIVE)
        .map(
            publication ->
                new ActivePublication(
                    publication.getId(),
                    publication.getAuthorMemberId(),
                    publication.getTitle(),
                    publication.getCreatedAt()));
  }

  @Override
  @Transactional(readOnly = true)
  public List<PublicationView> findVisible(Collection<UUID> publicationIds, UUID viewerMemberId) {
    if (publicationIds.isEmpty()) return List.of();
    Set<UUID> blockedAuthorIds = blocks.blockedMemberIds(viewerMemberId);
    Map<UUID, PublicationEntity> visible =
        publications.findByIdInAndLifecycle(publicationIds, PublicationLifecycle.ACTIVE).stream()
            .filter(
                publication ->
                    publication.getAuthorMemberId() == null
                        || !blockedAuthorIds.contains(publication.getAuthorMemberId()))
            .collect(Collectors.toMap(PublicationEntity::getId, Function.identity()));
    Map<UUID, List<String>> tags = communityTags.findAll("PUBLICATION", visible.keySet());
    Map<UUID, String> nicknames =
        members.nicknames(
            visible.values().stream()
                .flatMap(publication -> Stream.ofNullable(publication.getAuthorMemberId()))
                .collect(Collectors.toSet()));
    return publicationIds.stream()
        .map(visible::get)
        .filter(Objects::nonNull)
        .map(
            publication ->
                toView(
                    publication, nicknames, tags.getOrDefault(publication.getId(), List.of())))
        .toList();
  }

  private static PublicationView toView(
      PublicationEntity publication,
      Map<UUID, String> nicknames,
      List<String> animalCommunityCodes) {
    UUID authorId = publication.getAuthorMemberId();
    return new PublicationView(
        publication.getId(),
        publication.getType().name(),
        authorId,
        authorId == null ? null : nicknames.get(authorId),
        publication.getAnimalInterestCode(),
        animalCommunityCodes,
        publication.getTitle(),
        publication.getBody(),
        publication.getBodyStyles(),
        publication.getLifecycle().name(),
        publication.getCreatedAt(),
        publication.getUpdatedAt(),
        publication.getVersion());
  }
}
