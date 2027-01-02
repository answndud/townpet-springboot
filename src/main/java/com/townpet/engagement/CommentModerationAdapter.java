package com.townpet.engagement;

import com.townpet.common.LikePattern;
import com.townpet.engagement.api.CommentModeration;
import com.townpet.member.api.MemberDirectory;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import jakarta.persistence.EntityManager;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import java.util.ArrayList;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
class CommentModerationAdapter implements CommentModeration {
  private final CommentRepository comments;
  private final MemberDirectory members;
  private final EntityManager entityManager;

  CommentModerationAdapter(
      CommentRepository comments, MemberDirectory members, EntityManager entityManager) {
    this.members = members;
    this.comments = comments;
    this.entityManager = entityManager;
  }

  @Override
  @Transactional(readOnly = true)
  public List<CommentView> search(
      @Nullable String text,
      @Nullable UUID postId,
      @Nullable String authorType,
      @Nullable String lifecycle,
      @Nullable Instant createdAfter,
      @Nullable Instant createdBefore,
      int limit) {
    CommentLifecycle state = lifecycle == null ? null : CommentLifecycle.valueOf(lifecycle);
    var builder = entityManager.getCriteriaBuilder();
    var query = builder.createQuery(CommentEntity.class);
    Root<CommentEntity> comment = query.from(CommentEntity.class);
    var predicates = new ArrayList<Predicate>();
    if (text != null && !text.isBlank()) {
      String part = text.trim();
      String pattern = LikePattern.containing(part.toLowerCase(Locale.ROOT));
      Predicate inBody = builder.like(builder.lower(comment.get("body")), pattern, '\\');
      List<UUID> authors = members.findIdsByNickname(part);
      predicates.add(
          authors.isEmpty()
              ? inBody
              : builder.or(inBody, comment.get("authorMemberId").in(authors)));
    }
    if (postId != null) {
      predicates.add(
          builder.or(
              builder.equal(comment.get("publicationId"), postId),
              builder.equal(comment.get("contentId"), postId)));
    }
    if ("GUEST".equals(authorType)) {
      predicates.add(comment.get("guestAuthorId").isNotNull());
    } else if ("MEMBER".equals(authorType)) {
      predicates.add(comment.get("authorMemberId").isNotNull());
    }
    if (state != null) {
      predicates.add(builder.equal(comment.get("lifecycle"), state));
    }
    if (createdAfter != null) {
      predicates.add(builder.greaterThanOrEqualTo(comment.get("createdAt"), createdAfter));
    }
    if (createdBefore != null) {
      predicates.add(builder.lessThan(comment.get("createdAt"), createdBefore));
    }
    query
        .select(comment)
        .where(predicates.toArray(Predicate[]::new))
        .orderBy(
            builder.desc(comment.get("createdAt")), builder.desc(comment.get("id")));
    List<CommentEntity> found =
        entityManager.createQuery(query).setMaxResults(Math.clamp(limit, 1, 100)).getResultList();
    Map<UUID, String> nicknames =
        members.nicknames(
            found.stream()
                .map(CommentEntity::getAuthorMemberId)
                .filter(Objects::nonNull)
                .distinct()
                .toList());
    return found.stream().map(item -> view(item, nicknames)).toList();
  }

  @Override
  @Transactional(readOnly = true)
  public Optional<CommentView> find(UUID commentId) {
    return comments.findById(commentId).map(this::view);
  }

  @Override
  @Transactional
  public Optional<CommentView> delete(UUID commentId) {
    return comments
        .findById(commentId)
        .filter(comment -> comment.getLifecycle() == CommentLifecycle.ACTIVE)
        .map(
            comment -> {
              comment.deleteByModerator();
              return view(comments.saveAndFlush(comment));
            });
  }

  @Override
  @Transactional
  public Optional<CommentView> restore(UUID commentId) {
    return comments
        .findById(commentId)
        .filter(comment -> comment.getLifecycle() == CommentLifecycle.MODERATOR_DELETED)
        .map(
            comment -> {
              comment.restoreByModerator();
              return view(comments.saveAndFlush(comment));
            });
  }

  @Override
  @Transactional
  public int hideAllBy(UUID authorMemberId) {
    return comments.hideAllBy(authorMemberId);
  }

  @Override
  @Transactional
  public int showAllBy(UUID authorMemberId) {
    return comments.showAllHiddenTogether(authorMemberId);
  }

  @Override
  @Transactional(readOnly = true)
  public boolean isActive(UUID commentId) {
    return comments.findByIdAndLifecycle(commentId, CommentLifecycle.ACTIVE).isPresent();
  }

  private CommentView view(CommentEntity comment) {
    UUID author = comment.getAuthorMemberId();
    return view(comment, author == null ? Map.of() : members.nicknames(List.of(author)));
  }

  private static CommentView view(CommentEntity comment, Map<UUID, String> nicknames) {
    UUID author = comment.getAuthorMemberId();
    return new CommentView(
        comment.getId(),
        comment.getPublicationId(),
        comment.getTarget().path(),
        comment.getParentCommentId(),
        comment.getGuestAuthorId() == null ? "MEMBER" : "GUEST",
        author,
        author == null ? null : nicknames.get(author),
        comment.getLifecycle().name(),
        comment.getBody(),
        comment.getCreatedAt(),
        comment.getUpdatedAt(),
        comment.getVersion());
  }
}
