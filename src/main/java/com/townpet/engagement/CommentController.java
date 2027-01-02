package com.townpet.engagement;

import com.townpet.common.CurrentMember;
import com.townpet.common.MemberOnly;
import com.townpet.member.api.MemberDirectory;
import com.townpet.member.api.PostingGuard;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.lang.Nullable;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping({
  "/api/v1/publications/{publicationId}/comments",
  "/api/posts/{publicationId}/comments",
  "/api/v1/contents/{kind}/{publicationId}/comments"
})
class CommentController {
  private final PostingGuard guard;
  private final CommentService comments;
  private final MemberDirectory members;
  private final CommentLikes likes;

  CommentController(
      CommentService comments, MemberDirectory members, CommentLikes likes, PostingGuard guard) {
    this.guard = guard;
    this.comments = comments;
    this.members = members;
    this.likes = likes;
  }

  @GetMapping
  CommentListResponse list(
      @PathVariable(required = false) @Nullable String kind,
      @PathVariable UUID publicationId,
      @CurrentMember(required = false) @Nullable UUID currentMemberId,
      @RequestParam(required = false) @Nullable String cursor,
      @RequestParam(defaultValue = "200") int limit) {
    CommentService.CommentPage page = comments.list(new CommentTarget(kind, publicationId), currentMemberId, cursor, limit);
    return new CommentListResponse(toResponses(page.items(), currentMemberId), page.nextCursor());
  }

  @PostMapping
  @MemberOnly
  ResponseEntity<CommentResponse> create(
      @CurrentMember UUID currentMemberId,
      @PathVariable(required = false) @Nullable String kind,
      @PathVariable UUID publicationId,
      @Valid @RequestBody CreateCommentRequest request) {
    guard.comment(currentMemberId, request.body());
    CommentEntity comment =
        comments.create(
            currentMemberId, new CommentTarget(kind, publicationId), request.parentCommentId(), request.body());
    return ResponseEntity.status(HttpStatus.CREATED).body(toResponses(List.of(comment), currentMemberId).getFirst());
  }

  @DeleteMapping("/{commentId}")
  @MemberOnly
  ResponseEntity<Void> delete(
      @CurrentMember UUID currentMemberId,
      @PathVariable(required = false) @Nullable String kind,
      @PathVariable UUID publicationId,
      @PathVariable UUID commentId,
      @Valid @RequestBody DeleteCommentRequest request) {
    comments.delete(currentMemberId, new CommentTarget(kind, publicationId), commentId, request.version());
    return ResponseEntity.noContent().build();
  }

  @PatchMapping("/{commentId}")
  @MemberOnly
  CommentResponse edit(
      @CurrentMember UUID currentMemberId,
      @PathVariable(required = false) @Nullable String kind,
      @PathVariable UUID publicationId,
      @PathVariable UUID commentId,
      @Valid @RequestBody EditCommentRequest request) {
    guard.edit(currentMemberId, request.body());
    CommentEntity comment =
        comments.edit(currentMemberId, new CommentTarget(kind, publicationId), commentId, request.version(), request.body());
    return toResponses(List.of(comment), currentMemberId).getFirst();
  }

  @PutMapping("/{commentId}/like")
  @MemberOnly
  LikeResponse like(
      @CurrentMember UUID currentMemberId,
      @PathVariable(required = false) @Nullable String kind,
      @PathVariable UUID publicationId,
      @PathVariable UUID commentId,
      @Valid @RequestBody LikeRequest request) {
    CommentLikes.Like like =
        comments.like(
            currentMemberId, new CommentTarget(kind, publicationId), commentId, request.active());
    return new LikeResponse(like.active(), like.count());
  }

  private List<CommentResponse> toResponses(
      List<CommentEntity> page, @Nullable UUID viewerMemberId) {
    Map<UUID, String> nicknames =
        members.nicknames(
            page.stream()
                .flatMap(comment -> Stream.ofNullable(comment.getAuthorMemberId()))
                .collect(Collectors.toSet()));
    Map<UUID, CommentLikes.Like> found =
        likes.of(page.stream().map(CommentEntity::getId).toList(), viewerMemberId);
    return page.stream()
        .map(
            comment ->
                toResponse(
                    comment,
                    nicknames,
                    found.getOrDefault(comment.getId(), CommentLikes.Like.NONE)))
        .toList();
  }

  private static CommentResponse toResponse(
      CommentEntity comment, Map<UUID, String> nicknames, CommentLikes.Like like) {
    UUID authorId = comment.getAuthorMemberId();
    return new CommentResponse(
        comment.getId(),
        comment.getPublicationId(),
        authorId,
        authorId == null ? null : nicknames.get(authorId),
        comment.getGuestAuthorId() == null ? CommentAuthorType.MEMBER : CommentAuthorType.GUEST,
        comment.getParentCommentId(),
        comment.getBody(),
        comment.getLifecycle(),
        comment.getCreatedAt(),
        comment.getUpdatedAt(),
        comment.getVersion(),
        like.count(),
        like.active());
  }

  record CommentListResponse(List<CommentResponse> items, @Nullable String nextCursor) {}

  record CreateCommentRequest(
      @NotBlank @Size(max = 5000) String body, @Nullable UUID parentCommentId) {}

  record DeleteCommentRequest(@NotNull @Min(0) Long version) {}

  record EditCommentRequest(
      @NotBlank @Size(max = 5000) String body, @NotNull @Min(0) Long version) {}

  record CommentResponse(
      UUID id,
      @Nullable UUID publicationId,
      @Nullable UUID authorId,
      @Nullable String authorNickname,
      CommentAuthorType authorType,
      @Nullable UUID parentCommentId,
      String body,
      CommentLifecycle lifecycle,
      Instant createdAt,
      Instant updatedAt,
      long version,
      long likeCount,
      boolean liked) {}

  record LikeRequest(@NotNull Boolean active) {}

  record LikeResponse(boolean active, long count) {}
}
