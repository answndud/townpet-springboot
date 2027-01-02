package com.townpet.publication;

import com.townpet.catalog.api.AnimalCommunityTagger;
import com.townpet.catalog.api.AnimalInterestCatalog;
import com.townpet.common.DomainProblemException;
import com.townpet.common.EditWindow;
import com.townpet.common.GuestSender;
import com.townpet.common.LikePattern;
import com.townpet.common.PageCursor;
import com.townpet.common.TextSearch;
import com.townpet.member.api.MemberDirectory;
import com.townpet.publication.api.BodyStyle;
import com.townpet.publication.api.GuestDirectory;
import com.townpet.publication.api.PublicationModeration;
import com.townpet.relationship.api.BlockDirectory;
import java.time.Clock;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class PublicationService implements PublicationModeration {
  private final PublicationRepository publications;
  private final MemberDirectory members;
  private final BlockDirectory blocks;
  private final GuestDirectory guests;
  private final AnimalCommunityTagger communityTags;
  private final Clock clock;

  PublicationService(
      PublicationRepository publications,
      MemberDirectory members,
      BlockDirectory blocks,
      GuestDirectory guests,
      AnimalCommunityTagger communityTags,
      Clock clock) {
    this.publications = publications;
    this.members = members;
    this.blocks = blocks;
    this.guests = guests;
    this.communityTags = communityTags;
    this.clock = clock;
  }

  @Transactional
  PublicationEntity create(
      UUID memberId,
      PublicationType type,
      @Nullable String animalInterestCode,
      String title,
      String body,
      @Nullable List<BodyStyle> bodyStyles,
      @Nullable Collection<String> animalCommunityCodes) {
    if (!members.exists(memberId)) {
      throw new PublicationPolicyException("Member does not exist");
    }
    Boards boards = boards(animalInterestCode, animalCommunityCodes);
    PublicationEntity publication =
        new PublicationEntity(
            memberId,
            type == null ? PublicationType.FREE_BOARD : type,
            boards.animalInterestCode(),
            title.trim(),
            body.trim(),
            Instant.now(clock));
    return saveNew(publication, body, bodyStyles, boards);
  }

  private PublicationEntity saveNew(
      PublicationEntity post, String body, @Nullable List<BodyStyle> bodyStyles, Boards boards) {
    if (bodyStyles != null) post.setBodyStyles(BodyStyles.fit(body, bodyStyles));
    PublicationEntity publication = publications.save(post);
    communityTags.replace("PUBLICATION", publication.getId(), boards.communityCodes());
    return publication;
  }

  /** The animal boards a new post appears on. */
  private record Boards(@Nullable String animalInterestCode, Collection<String> communityCodes) {}

  private static Boards boards(
      @Nullable String animalInterestCode, @Nullable Collection<String> animalCommunityCodes) {
    String animal = normalizeAnimalInterestCode(animalInterestCode);
    if (animalCommunityCodes == null) {
      return new Boards(animal, animal == null ? Set.of() : Set.of(animal));
    }
    List<String> codes = normalizeAnimalCommunityCodes(animalCommunityCodes);
    if (animal != null && !codes.contains(animal)) {
      throw new PublicationPolicyException("Animal community codes are inconsistent");
    }
    return new Boards(animal == null && !codes.isEmpty() ? codes.getFirst() : animal, codes);
  }

  @Transactional(readOnly = true)
  Optional<PublicationEntity> findVisible(UUID publicationId, @Nullable UUID viewerMemberId) {
    return publications
        .findByIdAndLifecycle(publicationId, PublicationLifecycle.ACTIVE)
        .filter(
            publication ->
                viewerMemberId == null
                    || publication.getAuthorMemberId() == null
                    || !blocks.isBlocked(viewerMemberId, publication.getAuthorMemberId()));
  }

  /** Every guest post has its own password, so it can be managed from any browser. */
  @Transactional
  PublicationEntity createGuest(
      GuestSender sender,
      String password,
      @Nullable PublicationType type,
      @Nullable String animalInterestCode,
      String title,
      String body,
      @Nullable List<BodyStyle> bodyStyles,
      @Nullable Collection<String> animalCommunityCodes) {
    Boards boards = boards(animalInterestCode, animalCommunityCodes);
    GuestDirectory.GuestIdentity guest = guests.createAuthor(password, sender);
    PublicationEntity publication =
        PublicationEntity.forGuest(
            guest.internalId(),
            type == null ? PublicationType.FREE_BOARD : type,
            boards.animalInterestCode(),
            title,
            body,
            Instant.now(clock));
    return saveNew(publication, body, bodyStyles, boards);
  }

  @Transactional
  PublicationEntity editGuest(
      String password,
      UUID publicationId,
      long expectedVersion,
      String title,
      String body,
      @Nullable List<BodyStyle> bodyStyles) {
    PublicationEntity publication = requireGuestPost(publicationId, password);
    EditWindow.requireOpen(publication.getCreatedAt(), Instant.now(clock));
    requireCurrentVersion(publication, expectedVersion);
    restyle(publication, body, bodyStyles);
    publication.edit(
        publication.getAnimalInterestCode(), title.trim(), body.trim(), Instant.now(clock));
    return publications.saveAndFlush(publication);
  }

  @Transactional
  void deleteGuest(String password, UUID publicationId, long expectedVersion) {
    PublicationEntity publication = requireGuestPost(publicationId, password);
    requireCurrentVersion(publication, expectedVersion);
    publication.delete(Instant.now(clock));
    publications.saveAndFlush(publication);
  }

  /** Call before the edit. A caller that knows no styles keeps them only as long as the text they belong to. */
  private static void restyle(
      PublicationEntity publication, String body, @Nullable List<BodyStyle> bodyStyles) {
    if (bodyStyles != null) {
      publication.setBodyStyles(BodyStyles.fit(body, bodyStyles));
    } else if (!publication.getBody().equals(body.trim())) {
      publication.setBodyStyles(List.of());
    }
  }

  private PublicationEntity requireGuestPost(UUID publicationId, String password) {
    PublicationEntity publication =
        publications
            .findByIdAndLifecycle(publicationId, PublicationLifecycle.ACTIVE)
            .orElseThrow(PublicationNotFoundException::new);
    UUID guestAuthorId = publication.getGuestAuthorId();
    if (guestAuthorId == null) throw new PublicationOwnershipException();
    guests.authenticate(guestAuthorId, password);
    return publication;
  }

  @Transactional(readOnly = true)
  PublicationPage mine(
      UUID memberId,
      PublicationLifecycle lifecycle,
      @Nullable TextSearch search,
      @Nullable String cursor,
      int limit) {
    PageCursor.requireLimit(limit, 100);
    PageRequest window = PageRequest.of(0, limit + 1);
    List<PublicationEntity> rows =
        before(memberId, lifecycle, search, PageCursor.newestUnless(cursor), window);
    boolean hasMore = rows.size() > limit;
    List<PublicationEntity> page = hasMore ? rows.subList(0, limit) : rows;
    String next =
        hasMore
            ? new PageCursor(page.getLast().getCreatedAt(), page.getLast().getId()).encode()
            : null;
    return new PublicationPage(List.copyOf(page), next);
  }

  private List<PublicationEntity> before(
      UUID memberId,
      PublicationLifecycle lifecycle,
      @Nullable TextSearch search,
      PageCursor cursor,
      PageRequest window) {
    if (search == null) {
      return publications.findAuthorPageBefore(
          memberId, lifecycle, cursor.createdAt(), cursor.id(), window);
    }
    return publications.searchAuthorPageBefore(
        memberId,
        lifecycle,
        cursor.createdAt(),
        cursor.id(),
        LikePattern.containing(search.text()),
        search.inTitle(),
        search.inBody(),
        window);
  }

  record PublicationPage(List<PublicationEntity> items, @Nullable String nextCursor) {}

  @Transactional(readOnly = true)
  List<String> animalCommunityCodes(UUID publicationId) {
    return communityTags.find("PUBLICATION", publicationId);
  }

  @Transactional(readOnly = true)
  Map<UUID, List<String>> animalCommunityCodes(Collection<UUID> publicationIds) {
    return communityTags.findAll("PUBLICATION", publicationIds);
  }

  @Override
  @Transactional
  public int setAuthorContentVisibility(UUID authorMemberId, boolean visible) {
    java.time.Instant now = java.time.Instant.now(clock);
    if (visible) {
      return publications.restoreBulkHiddenByAuthor(authorMemberId, java.sql.Timestamp.from(now));
    }
    return publications.updateLifecycleByAuthor(
        authorMemberId, PublicationLifecycle.ACTIVE, PublicationLifecycle.HIDDEN, now);
  }

  @Override
  @Transactional(readOnly = true)
  public Optional<PostView> find(UUID publicationId) {
    return publications
        .findById(publicationId)
        .map(
            post ->
                new PostView(
                    post.getId(),
                    post.getAuthorMemberId(),
                    post.getTitle(),
                    post.getBody(),
                    post.getLifecycle() == PublicationLifecycle.ACTIVE));
  }

  @Transactional
  PublicationEntity edit(
      UUID memberId,
      UUID publicationId,
      long expectedVersion,
      @Nullable PublicationType type,
      @Nullable String animalInterestCode,
      String title,
      String body,
      @Nullable List<BodyStyle> bodyStyles,
      @Nullable Collection<String> animalCommunityCodes) {
    PublicationEntity publication = ownedActivePublication(memberId, publicationId);
    EditWindow.requireOpen(publication.getCreatedAt(), Instant.now(clock));
    requireCurrentVersion(publication, expectedVersion);
    if (!members.exists(memberId)) {
      throw new PublicationPolicyException("Member does not exist");
    }
    boolean replacesCommunityCodes = animalCommunityCodes != null;
    List<String> normalizedCommunityCodes = normalizeAnimalCommunityCodes(animalCommunityCodes);
    String normalizedAnimalInterestCode = normalizeAnimalInterestCode(animalInterestCode);
    if (replacesCommunityCodes) {
      if (normalizedAnimalInterestCode != null
          && !normalizedCommunityCodes.contains(normalizedAnimalInterestCode)) {
        throw new PublicationPolicyException("Animal community codes are inconsistent");
      }
      if (normalizedAnimalInterestCode == null && !normalizedCommunityCodes.isEmpty()) {
        normalizedAnimalInterestCode = normalizedCommunityCodes.getFirst();
      }
    }
    String resolvedAnimalInterestCode =
        replacesCommunityCodes
            ? normalizedAnimalInterestCode
            : (animalInterestCode == null
                ? publication.getAnimalInterestCode()
                : normalizedAnimalInterestCode);
    restyle(publication, body, bodyStyles);
    publication.edit(
        type == null ? publication.getType() : type,
        resolvedAnimalInterestCode,
        title.trim(),
        body.trim(),
        java.time.Instant.now(clock));
    PublicationEntity saved = publications.saveAndFlush(publication);
    if (replacesCommunityCodes) {
      communityTags.replace("PUBLICATION", saved.getId(), normalizedCommunityCodes);
    } else if (animalInterestCode != null) {
      communityTags.replace("PUBLICATION", saved.getId(), Set.of(animalInterestCode));
    }
    return saved;
  }

  @Transactional
  PublicationEntity delete(UUID memberId, UUID publicationId, long expectedVersion) {
    PublicationEntity publication = ownedActivePublication(memberId, publicationId);
    requireCurrentVersion(publication, expectedVersion);
    publication.delete(java.time.Instant.now(clock));
    return publications.saveAndFlush(publication);
  }

  @Transactional
  PublicationEntity restore(UUID memberId, UUID publicationId, long expectedVersion) {
    PublicationEntity publication =
        publications
            .findByIdAndLifecycle(publicationId, PublicationLifecycle.DELETED)
            .orElseThrow(PublicationNotFoundException::new);
    if (!memberId.equals(publication.getAuthorMemberId())) {
      throw new PublicationOwnershipException();
    }
    requireCurrentVersion(publication, expectedVersion);
    // A bulk hide skips deleted posts, so one that came after the deletion is checked here.
    boolean hiddenInBulk =
        publications
            .findLastBulkAction(memberId, java.sql.Timestamp.from(publication.getUpdatedAt()))
            .filter("HIDE_CONTENT"::equals)
            .isPresent();
    if (hiddenInBulk || publications.countHidesWhileDeleted(publicationId) > 0) {
      throw new PublicationStateConflictException();
    }
    publication.restore(java.time.Instant.now(clock));
    return publications.saveAndFlush(publication);
  }

  private PublicationEntity ownedActivePublication(UUID memberId, UUID publicationId) {
    PublicationEntity publication =
        publications
            .findByIdAndLifecycle(publicationId, PublicationLifecycle.ACTIVE)
            .orElseThrow(PublicationNotFoundException::new);
    if (!memberId.equals(publication.getAuthorMemberId())) {
      throw new PublicationOwnershipException();
    }
    return publication;
  }

  private static void requireCurrentVersion(PublicationEntity publication, long expectedVersion) {
    if (publication.getVersion() != expectedVersion) {
      throw new PublicationVersionConflictException();
    }
  }

  @Nullable
  private static String normalizeAnimalInterestCode(@Nullable String code) {
    if (code == null || code.isBlank()) return null;
    String normalized = code.trim().toUpperCase(java.util.Locale.ROOT);
    if (!AnimalInterestCatalog.codes().contains(normalized)) {
      throw new PublicationPolicyException("Invalid animal interest code");
    }
    return normalized;
  }

  private static List<String> normalizeAnimalCommunityCodes(
      @Nullable Collection<String> animalCommunityCodes) {
    if (animalCommunityCodes == null) return List.of();
    if (animalCommunityCodes.stream().anyMatch(code -> code == null || code.isBlank())) {
      throw new PublicationPolicyException("Invalid animal community code");
    }
    List<String> normalized =
        animalCommunityCodes.stream()
            .map(code -> code.trim().toUpperCase(Locale.ROOT))
            .distinct()
            .toList();
    if (!AnimalInterestCatalog.codes().containsAll(normalized)) {
      throw new PublicationPolicyException("Invalid animal community code");
    }
    return normalized;
  }
}

final class PublicationPolicyException extends DomainProblemException {
  PublicationPolicyException(String message) {
    super(HttpStatus.BAD_REQUEST, "PUBLICATION_POLICY", message);
  }
}

final class PublicationNotFoundException extends DomainProblemException {
  PublicationNotFoundException() {
    super(HttpStatus.NOT_FOUND, "PUBLICATION_NOT_FOUND");
  }
}

final class PublicationOwnershipException extends DomainProblemException {
  PublicationOwnershipException() {
    super(HttpStatus.FORBIDDEN, "PUBLICATION_OWNERSHIP");
  }
}

final class PublicationVersionConflictException extends DomainProblemException {
  PublicationVersionConflictException() {
    super(HttpStatus.CONFLICT, "PUBLICATION_VERSION_CONFLICT");
  }
}

final class PublicationStateConflictException extends DomainProblemException {
  PublicationStateConflictException() {
    super(HttpStatus.CONFLICT, "PUBLICATION_STATE_CONFLICT");
  }
}
