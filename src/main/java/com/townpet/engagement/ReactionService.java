package com.townpet.engagement;

import com.townpet.common.DomainProblemException;
import com.townpet.notification.api.NotificationEvent;
import com.townpet.publication.api.ActivePublication;
import com.townpet.publication.api.PublicationAccess;
import com.townpet.relationship.api.BlockDirectory;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class ReactionService {
  private static final ReactionType TYPE = ReactionType.LIKE;

  private final ReactionRepository reactions;
  private final PublicationAccess publications;
  private final BlockDirectory blocks;
  private final Clock clock;
  private final ApplicationEventPublisher events;

  ReactionService(
      ReactionRepository reactions,
      PublicationAccess publications,
      BlockDirectory blocks,
      ApplicationEventPublisher events,
      Clock clock) {
    this.reactions = reactions;
    this.publications = publications;
    this.blocks = blocks;
    this.events = events;
    this.clock = clock;
  }

  @Transactional(readOnly = true)
  ReactionState state(UUID publicationId, @Nullable UUID memberId) {
    requireAccessiblePublication(publicationId, memberId);
    boolean active =
        memberId != null
            && reactions
                .findByPublicationIdAndAuthorMemberIdAndType(publicationId, memberId, TYPE)
                .isPresent();
    return new ReactionState(active, reactions.countByPublicationIdAndType(publicationId, TYPE));
  }

  @Transactional
  ReactionState set(UUID memberId, UUID publicationId, boolean active) {
    ActivePublication publication = requireAccessiblePublication(publicationId, memberId);
    var existing =
        reactions.findByPublicationIdAndAuthorMemberIdAndType(publicationId, memberId, TYPE);
    if (active && existing.isEmpty()) {
      try {
        reactions.saveAndFlush(new ReactionEntity(publicationId, memberId, TYPE, Instant.now(clock)));
        Optional.ofNullable(publication.authorMemberId())
            .ifPresent(
                recipient ->
                    events.publishEvent(
                        new NotificationEvent(
                            recipient,
                            likeEventId(publicationId, memberId),
                            memberId,
                            "REACTION",
                            "새 추천이 도착했습니다",
                            "글 제목: " + publication.title(),
                            "/posts/" + publicationId)));
      } catch (DataIntegrityViolationException exception) {
        throw new ReactionPublicationNotFoundException();
      }
    } else if (!active) {
      existing.ifPresent(reactions::delete);
    }
    return new ReactionState(active, reactions.countByPublicationIdAndType(publicationId, TYPE));
  }

  /** The same for every like by this member, so taking it back and liking again notifies once. */
  private static UUID likeEventId(UUID publicationId, UUID memberId) {
    return UUID.nameUUIDFromBytes(
        ("like:" + publicationId + ":" + memberId).getBytes(StandardCharsets.UTF_8));
  }

  private ActivePublication requireAccessiblePublication(
      UUID publicationId, @Nullable UUID viewerMemberId) {
    ActivePublication publication =
        publications
            .findActive(publicationId)
            .orElseThrow(ReactionPublicationNotFoundException::new);
    UUID authorId = publication.authorMemberId();
    if (viewerMemberId != null
        && authorId != null
        && blocks.isBlocked(viewerMemberId, authorId)) {
      throw new ReactionPublicationNotFoundException();
    }
    return publication;
  }

  record ReactionState(boolean active, long count) {}
}

final class ReactionPublicationNotFoundException extends DomainProblemException {
  ReactionPublicationNotFoundException() {
    super(HttpStatus.NOT_FOUND, "REACTION_PUBLICATION_NOT_FOUND");
  }
}
