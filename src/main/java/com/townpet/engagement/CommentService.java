package com.townpet.engagement;

import com.townpet.common.GuestSender;
import com.townpet.common.DomainProblemException;
import com.townpet.common.EditWindow;
import com.townpet.common.ModeratedContent;
import com.townpet.common.PageCursor;
import com.townpet.common.UuidV7;
import com.townpet.notification.api.NotificationEvent;
import com.townpet.publication.api.GuestDirectory;
import com.townpet.publication.api.PublicationAccess;
import com.townpet.relationship.api.BlockDirectory;
import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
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
  // An id that no member has, for a query that needs one.
  private static final UUID NOBODY = new UUID(0, 0);

  private final CommentRepository comments;
  private final PublicationAccess publications;
  private final List<ModeratedContent> contents;
  private final BlockDirectory blocks;
  private final GuestDirectory guests;
  private final CommentLikes likes;
  private final ApplicationEventPublisher events;
  private final Clock clock;

  CommentService(
      CommentRepository comments,
      PublicationAccess publications,
      List<ModeratedContent> contents,
      BlockDirectory blocks,
      GuestDirectory guests,
      CommentLikes likes,
      ApplicationEventPublisher events,
      Clock clock) {
    this.comments = comments;
    this.publications = publications;
    this.contents = contents;
    this.blocks = blocks;
    this.guests = guests;
    this.likes = likes;
    this.events = events;
    this.clock = clock;
  }

  @Transactional
  CommentEntity createGuest(
      GuestSender sender,
      String password,
      CommentTarget target,
      @Nullable UUID parentCommentId,
      String body) {
    Post post = requireAccessiblePost(target, null);
    CommentEntity parent = findParent(target, parentCommentId, null);
    GuestDirectory.GuestIdentity guest = guests.createAuthor(password, sender);
    CommentEntity comment =
        comments.saveAndFlush(
            CommentEntity.forGuest(
                target, guest.internalId(), threadOf(parent), body, Instant.now(clock)));
    notifyOfComment(target, post, parent, null);
    return comment;
  }

  @Transactional
  void deleteGuest(
      String password, CommentTarget target, UUID commentId, long expectedVersion) {
    requireAccessiblePost(target, null);
    CommentEntity comment = activeComment(commentId);
    if (!comment.getTarget().equals(target)) throw new CommentNotFoundException();
    if (comment.getGuestAuthorId() == null) throw new CommentOwnershipException();
    guests.authenticate(comment.getGuestAuthorId(), password);
    if (comment.getVersion() != expectedVersion) throw new CommentVersionConflictException();
    comment.delete(Instant.now(clock));
    comments.saveAndFlush(comment);
  }

  @Transactional
  CommentEntity editGuest(
      String password, CommentTarget target, UUID commentId, long expectedVersion, String body) {
    requireAccessiblePost(target, null);
    CommentEntity comment = activeComment(commentId);
    if (!comment.getTarget().equals(target)) throw new CommentNotFoundException();
    if (comment.getGuestAuthorId() == null) throw new CommentOwnershipException();
    guests.authenticate(comment.getGuestAuthorId(), password);
    if (comment.getVersion() != expectedVersion) throw new CommentVersionConflictException();
    return saveEdit(comment, body);
  }

  private CommentEntity saveEdit(CommentEntity comment, String body) {
    Instant now = Instant.now(clock);
    EditWindow.requireOpen(comment.getCreatedAt(), now);
    comment.edit(body, now);
    return comments.saveAndFlush(comment);
  }

  @Transactional(readOnly = true)
  CommentPage list(
      CommentTarget target, @Nullable UUID viewerMemberId, @Nullable String cursor, int limit) {
    requireAccessiblePost(target, viewerMemberId);
    PageCursor.requireLimit(limit, PageCursor.MAX_LIMIT);
    PageCursor after = cursor == null || cursor.isBlank() ? null : PageCursor.decode(cursor);
    Set<UUID> blocked = viewerMemberId == null ? Set.of() : blocks.blockedMemberIds(viewerMemberId);
    List<CommentEntity> rows =
        page(
            target,
            blocked.isEmpty() ? Set.of(NOBODY) : blocked,
            after,
            PageRequest.of(0, limit + 1));
    boolean hasMore = rows.size() > limit;
    List<CommentEntity> page = hasMore ? rows.subList(0, limit) : rows;
    String next =
        hasMore
            ? new PageCursor(page.getLast().getCreatedAt(), page.getLast().getId()).encode()
            : null;
    return new CommentPage(List.copyOf(page), next);
  }

  private List<CommentEntity> page(
      CommentTarget target, Set<UUID> hidden, @Nullable PageCursor after, PageRequest window) {
    String kind = target.kind();
    if (kind == null) {
      return after == null
          ? comments.findFirstPage(target.id(), CommentLifecycle.ACTIVE, hidden, window)
          : comments.findPageAfter(
              target.id(), CommentLifecycle.ACTIVE, hidden, after.createdAt(), after.id(), window);
    }
    return after == null
        ? comments.findFirstContentPage(kind, target.id(), CommentLifecycle.ACTIVE, hidden, window)
        : comments.findContentPageAfter(
            kind,
            target.id(),
            CommentLifecycle.ACTIVE,
            hidden,
            after.createdAt(),
            after.id(),
            window);
  }

  record CommentPage(List<CommentEntity> items, @Nullable String nextCursor) {}

  @Transactional
  CommentEntity create(
      UUID memberId, CommentTarget target, @Nullable UUID parentCommentId, String body) {
    Post post = requireAccessiblePost(target, memberId);
    CommentEntity parent = findParent(target, parentCommentId, memberId);
    try {
      CommentEntity comment =
          comments.saveAndFlush(
              new CommentEntity(
                  target, memberId, threadOf(parent), body.trim(), Instant.now(clock)));
      notifyOfComment(target, post, parent, memberId);
      return comment;
    } catch (DataIntegrityViolationException exception) {
      throw new CommentPublicationNotFoundException();
    }
  }

  /** Members may take back their words even where they can no longer read the post. */
  @Transactional
  void delete(UUID memberId, CommentTarget target, UUID commentId, long expectedVersion) {
    CommentEntity comment =
        comments
            .findByIdAndLifecycle(commentId, CommentLifecycle.ACTIVE)
            .orElseThrow(CommentNotFoundException::new);
    if (!comment.getTarget().equals(target)) {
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
      UUID memberId, CommentTarget target, UUID commentId, long expectedVersion, String body) {
    requireAccessiblePost(target, memberId);
    CommentEntity comment = activeComment(commentId);
    if (!comment.getTarget().equals(target)) throw new CommentNotFoundException();
    requireOwnershipAndVersion(comment, memberId, expectedVersion);
    return saveEdit(comment, body);
  }

  @Transactional
  CommentEntity editById(UUID memberId, UUID commentId, long expectedVersion, String body) {
    CommentEntity comment = activeComment(commentId);
    requireAccessiblePost(comment.getTarget(), memberId);
    requireOwnershipAndVersion(comment, memberId, expectedVersion);
    return saveEdit(comment, body);
  }

  @Transactional
  void deleteById(UUID memberId, UUID commentId, long expectedVersion) {
    CommentEntity comment = activeComment(commentId);
    requireOwnershipAndVersion(comment, memberId, expectedVersion);
    comment.delete(Instant.now(clock));
    comments.saveAndFlush(comment);
  }

  @Transactional
  CommentLikes.Like like(UUID memberId, CommentTarget target, UUID commentId, boolean active) {
    requireAccessiblePost(target, memberId);
    CommentEntity comment = activeComment(commentId);
    if (!comment.getTarget().equals(target)) throw new CommentNotFoundException();
    UUID commenter = comment.getAuthorMemberId();
    if (commenter != null && blocks.isBlocked(memberId, commenter)) {
      throw new CommentNotFoundException();
    }
    likes.set(commentId, memberId, active);
    return likes.of(Set.of(commentId), memberId).getOrDefault(commentId, CommentLikes.Like.NONE);
  }

  @Nullable
  private CommentEntity findParent(
      CommentTarget target, @Nullable UUID parentCommentId, @Nullable UUID writer) {
    if (parentCommentId == null) return null;
    CommentEntity parent = activeComment(parentCommentId);
    if (!parent.getTarget().equals(target)) throw new CommentNotFoundException();
    UUID commenter = parent.getAuthorMemberId();
    if (writer != null && commenter != null && blocks.isBlocked(writer, commenter)) {
      throw new CommentNotFoundException();
    }
    return parent;
  }

  /** Replies stay one level deep: an answer to a reply goes under the same comment. */
  @Nullable
  private static UUID threadOf(@Nullable CommentEntity answered) {
    if (answered == null) return null;
    UUID thread = answered.getParentCommentId();
    return thread == null ? answered.getId() : thread;
  }

  /** Whose comment or reply was answered, and whose comment the thread is under. */
  private Set<UUID> answeredMembers(CommentEntity answered) {
    Set<UUID> members = new LinkedHashSet<>();
    if (answered.getAuthorMemberId() != null) members.add(answered.getAuthorMemberId());
    UUID thread = answered.getParentCommentId();
    if (thread != null) {
      comments
          .findByIdAndLifecycle(thread, CommentLifecycle.ACTIVE)
          .map(CommentEntity::getAuthorMemberId)
          .ifPresent(members::add);
    }
    return members;
  }

  /** Tells the author of the post, and for a reply also those who were answered. */
  private void notifyOfComment(
      CommentTarget target,
      Post post,
      @Nullable CommentEntity parent,
      @Nullable UUID actor) {
    String path = target.path() + "#comments";
    String body = "글 제목: " + post.title();
    UUID author = post.author();
    if (author != null) {
      events.publishEvent(
          new NotificationEvent(
              author,
              UuidV7.randomUuid(),
              actor,
              "COMMENT",
              "새 댓글이 달렸습니다",
              body,
              path));
    }
    if (parent == null) return;
    for (UUID commenter : answeredMembers(parent)) {
      if (commenter.equals(author)) continue;
      events.publishEvent(
          new NotificationEvent(
              commenter,
              UuidV7.randomUuid(),
              actor,
              "REPLY",
              "새 답글이 달렸습니다",
              body,
              path));
    }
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

  /** The author is null for a guest's post. */
  private record Post(@Nullable UUID author, String title) {}

  private Post requireAccessiblePost(CommentTarget target, @Nullable UUID viewerMemberId) {
    Post post = findPost(target, viewerMemberId);
    if (viewerMemberId != null
        && post.author() != null
        && blocks.isBlocked(viewerMemberId, post.author())) {
      throw new CommentPublicationNotFoundException();
    }
    return post;
  }

  private Post findPost(CommentTarget target, @Nullable UUID viewerMemberId) {
    if (target.kind() == null) {
      return publications
          .findActive(target.id())
          .map(publication -> new Post(publication.authorMemberId(), publication.title()))
          .orElseThrow(CommentPublicationNotFoundException::new);
    }
    return contents.stream()
        .filter(content -> content.kind().equals(target.kind()))
        .findFirst()
        .flatMap(content -> content.findReadable(target.id(), viewerMemberId))
        .map(item -> new Post(item.authorMemberId(), item.title()))
        .orElseThrow(CommentPublicationNotFoundException::new);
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
