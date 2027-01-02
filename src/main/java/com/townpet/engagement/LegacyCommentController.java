package com.townpet.engagement;

import com.townpet.common.CurrentMember;
import com.townpet.common.MemberOnly;
import com.townpet.member.api.PostingGuard;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/comments")
class LegacyCommentController {
  private final PostingGuard guard;
  private final CommentService comments;
  private final CommentLikes likes;

  LegacyCommentController(CommentService comments, CommentLikes likes, PostingGuard guard) {
    this.guard = guard;
    this.comments = comments;
    this.likes = likes;
  }

  @PatchMapping("/{id}")
  @MemberOnly
  CommentController.CommentResponse edit(
      @CurrentMember UUID currentMemberId,
      @PathVariable UUID id,
      @Valid @RequestBody CommentController.EditCommentRequest request) {
    guard.edit(currentMemberId, request.body());
    CommentEntity comment =
        comments.editById(currentMemberId, id, request.version(), request.body());
    return response(
        comment, likes.of(List.of(id), currentMemberId).getOrDefault(id, CommentLikes.Like.NONE));
  }

  @DeleteMapping("/{id}")
  @MemberOnly
  void delete(
      @CurrentMember UUID currentMemberId,
      @PathVariable UUID id,
      @Valid @RequestBody CommentController.DeleteCommentRequest request) {
    comments.deleteById(currentMemberId, id, request.version());
  }

  private static CommentController.CommentResponse response(
      CommentEntity comment, CommentLikes.Like like) {
    return new CommentController.CommentResponse(
        comment.getId(),
        comment.getPublicationId(),
        comment.getAuthorMemberId(),
        null,
        CommentAuthorType.MEMBER,
        comment.getParentCommentId(),
        comment.getBody(),
        comment.getLifecycle(),
        comment.getCreatedAt(),
        comment.getUpdatedAt(),
        comment.getVersion(),
        like.count(),
        like.active());
  }
}
