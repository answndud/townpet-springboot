package com.townpet.engagement;

import com.townpet.common.DomainProblemException;
import com.townpet.common.PageCursor;
import com.townpet.common.UuidV7;
import com.townpet.notification.api.NotificationEvent;
import com.townpet.publication.api.ActivePublication;
import com.townpet.publication.api.GuestDirectory;
import com.townpet.publication.api.PublicationAccess;
import com.townpet.relationship.api.BlockDirectory;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class CommentService {
  private final CommentRepository comments;
  private final PublicationAccess publications;
  private final BlockDirectory blocks;
  private final GuestDirectory guests;
  private final ApplicationEventPublisher events;
  private final Clock clock;

  CommentService(
      CommentRepository comments,
      PublicationAccess publications,
      BlockDirectory blocks,
      GuestDirectory guests,
      ApplicationEventPublisher events,
      Clock clock) {
    this.comments = comments;
    this.publications = publications;
    this.blocks = blocks;
    this.guests = guests;
    this.events = events;
    this.clock = clock;
  }

  @Transactional
  CommentEntity createGuest(
      String password,
      UUID publicationId,
      @Nullable UUID parentCommentId,
      String body) {
    ActivePublication publication = requireAccessiblePublication(publicationId, null);
    CommentEntity parent = findParent(publicationId, parentCommentId);
    GuestDirectory.GuestIdentity guest = guests.createCommentAuthor(password);
    CommentEntity comment =
        comments.saveAndFlush(
            CommentEntity.forGuest(
                publicationId, guest.internalId(), parentCommentId, body, Instant.now(clock)));
    notifyOfComment(publication, parent, null);
    return comment;
  }

  @Transactional
  void deleteGuest(
      String password, UUID publicationId, UUID commentId, long expectedVersion) {
    requireAccessiblePublication(publicationId, null);
    CommentEntity comment = activeComment(commentId);
    if (!comment.getPublicationId().equals(publicationId)) throw new CommentNotFoundException();
    if (comment.getGuestAuthorId() == null) throw new CommentOwnershipException();
    guests.authenticateByInternalId(comment.getGuestAuthorId(), password);
    if (comment.getVersion() != expectedVersion) throw new CommentVersionConflictException();
    comment.delete(Instant.now(clock));
    comments.saveAndFlush(comment);
  }

  @Transactional
  CommentEntity editGuest(
      String password, UUID publicationId, UUID commentId, long expectedVersion, String body) {
    requireAccessiblePublication(publicationId, null);
    CommentEntity comment = activeComment(commentId);
    if (!comment.getPublicationId().equals(publicationId)) throw new CommentNotFoundException();
    if (comment.getGuestAuthorId() == null) throw new CommentOwnershipException();
    guests.authenticateByInternalId(comment.getGuestAuthorId(), password);
    if (comment.getVersion() != expectedVersion) throw new CommentVersionConflictException();
    comment.edit(body, Instant.now(clock));
    return comments.saveAndFlush(comment);
  }

  @Transactional(readOnly = true)
  CommentPage list(
      UUID publicationId, @Nullable UUID viewerMemberId, @Nullable String cursor, int limit) {
    requireAccessiblePublication(publicationId, viewerMemberId);
    PageCursor.requireLimit(limit, PageCursor.MAX_LIMIT);
    PageRequest window = PageRequest.of(0, limit + 1);
    List<CommentEntity> rows =
        cursor == null || cursor.isBlank()
            ? comments.findFirstPage(publicationId, CommentLifecycle.ACTIVE, window)
            : afterCursor(publicationId, PageCursor.decode(cursor), window);
    boolean hasMore = rows.size() > limit;
    List<CommentEntity> page = hasMore ? rows.subList(0, limit) : rows;
    String next =
        hasMore
            ? new PageCursor(page.getLast().getCreatedAt(), page.getLast().getId()).encode()
            : null;
    return new CommentPage(List.copyOf(page), next);
  }

  private List<CommentEntity> afterCursor(UUID publicationId, PageCursor cursor, PageRequest page) {
    return comments.findPageAfter(
        publicationId, CommentLifecycle.ACTIVE, cursor.createdAt(), cursor.id(), page);
  }

  record CommentPage(List<CommentEntity> items, @Nullable String nextCursor) {}

  @Transactional
  CommentEntity create(
      UUID memberId, UUID publicationId, @Nullable UUID parentCommentId, String body) {
    ActivePublication publication = requireAccessiblePublication(publicationId, memberId);
    CommentEntity parent = findParent(publicationId, parentCommentId);
    try {
      CommentEntity comment =
          comments.saveAndFlush(
              new CommentEntity(
                  publicationId, memberId, parentCommentId, body.trim(), Instant.now(clock)));
      notifyOfComment(publication, parent, memberId);
      return comment;
    } catch (DataIntegrityViolationException exception) {
      throw new CommentPublicationNotFoundException();
    }
  }

  @Transactional
  void delete(UUID memberId, UUID publicationId, UUID commentId, long expectedVersion) {
    requireAccessiblePublication(publicationId, memberId);
    CommentEntity comment =
        comments
            .findByIdAndLifecycle(commentId, CommentLifecycle.ACTIVE)
            .orElseThrow(CommentNotFoundException::new);
    if (!comment.getPublicationId().equals(publicationId)) {
      throw new CommentNotFoundException();
    }
    if (!comment.isAuthoredByMember(memberId)) {
      throw new CommentOwnershipException();
    }
    if (comment.getVersion() != expectedVersion) {
      throw new CommentVersionConflictException();
    }
    comment.delete(Instant.now(clock));
    comments.saveAndFlush(comment);
  }

  @Transactional
  CommentEntity edit(
      UUID memberId, UUID publicationId, UUID commentId, long expectedVersion, String body) {
    requireAccessiblePublication(publicationId, memberId);
    CommentEntity comment = activeComment(commentId);
    if (!comment.getPublicationId().equals(publicationId)) throw new CommentNotFoundException();
    requireOwnershipAndVersion(comment, memberId, expectedVersion);
    comment.edit(body, Instant.now(clock));
    return comments.saveAndFlush(comment);
  }

  @Transactional
  CommentEntity editById(UUID memberId, UUID commentId, long expectedVersion, String body) {
    CommentEntity comment = activeComment(commentId);
    requireAccessiblePublication(comment.getPublicationId(), memberId);
    requireOwnershipAndVersion(comment, memberId, expectedVersion);
    comment.edit(body, Instant.now(clock));
    return comments.saveAndFlush(comment);
  }

  @Transactional
  void deleteById(UUID memberId, UUID commentId, long expectedVersion) {
    CommentEntity comment = activeComment(commentId);
    requireAccessiblePublication(comment.getPublicationId(), memberId);
    requireOwnershipAndVersion(comment, memberId, expectedVersion);
    comment.delete(Instant.now(clock));
    comments.saveAndFlush(comment);
  }

  @Nullable
  private CommentEntity findParent(UUID publicationId, @Nullable UUID parentCommentId) {
    if (parentCommentId == null) return null;
    CommentEntity parent = activeComment(parentCommentId);
    if (!parent.getPublicationId().equals(publicationId)) throw new CommentNotFoundException();
    if (parent.getParentCommentId() != null) throw new CommentReplyDepthExceededException();
    return parent;
  }

  /** Tells the author of the publication, and for a reply also the author of the comment. */
  private void notifyOfComment(
      ActivePublication publication, @Nullable CommentEntity parent, @Nullable UUID actor) {
    String path = "/posts/" + publication.id() + "#comments";
    UUID author = publication.authorMemberId();
    if (author != null) {
      events.publishEvent(
          new NotificationEvent(
              author,
              UuidV7.randomUuid(),
              actor,
              "COMMENT",
              "새 댓글이 달렸습니다",
              "게시글에 새로운 댓글이 등록되었습니다.",
              path));
    }
    UUID commenter = parent == null ? null : parent.getAuthorMemberId();
    if (commenter == null
        || commenter.equals(author)
        || (actor != null && blocks.isBlocked(actor, commenter))) {
      return;
    }
    events.publishEvent(
        new NotificationEvent(
            commenter,
            UuidV7.randomUuid(),
            actor,
            "REPLY",
            "새 답글이 달렸습니다",
            "내 댓글에 새로운 답글이 등록되었습니다.",
            path));
  }

  private CommentEntity activeComment(UUID commentId) {
    return comments
        .findByIdAndLifecycle(commentId, CommentLifecycle.ACTIVE)
        .orElseThrow(CommentNotFoundException::new);
  }

  private static void requireOwnershipAndVersion(
      CommentEntity comment, UUID memberId, long expectedVersion) {
    if (!comment.isAuthoredByMember(memberId)) throw new CommentOwnershipException();
    if (comment.getVersion() != expectedVersion) throw new CommentVersionConflictException();
  }

  private ActivePublication requireAccessiblePublication(
      UUID publicationId, @Nullable UUID viewerMemberId) {
    ActivePublication publication =
        publications
            .findActive(publicationId)
            .orElseThrow(CommentPublicationNotFoundException::new);
    UUID authorId = publication.authorMemberId();
    if (viewerMemberId != null
        && authorId != null
        && blocks.isBlocked(viewerMemberId, authorId)) {
      throw new CommentPublicationNotFoundException();
    }
    return publication;
  }
}

final class CommentPublicationNotFoundException extends DomainProblemException {
  CommentPublicationNotFoundException() {
    super(HttpStatus.NOT_FOUND, "COMMENT_PUBLICATION_NOT_FOUND");
  }
}

final class CommentNotFoundException extends DomainProblemException {
  CommentNotFoundException() {
    super(HttpStatus.NOT_FOUND, "COMMENT_NOT_FOUND");
  }
}

final class CommentOwnershipException extends DomainProblemException {
  CommentOwnershipException() {
    super(HttpStatus.FORBIDDEN, "COMMENT_OWNERSHIP");
  }
}

final class CommentVersionConflictException extends DomainProblemException {
  CommentVersionConflictException() {
    super(HttpStatus.CONFLICT, "COMMENT_VERSION_CONFLICT");
  }
}

final class CommentReplyDepthExceededException extends DomainProblemException {
  CommentReplyDepthExceededException() {
    super(HttpStatus.BAD_REQUEST, "COMMENT_REPLY_DEPTH_EXCEEDED");
  }
}
