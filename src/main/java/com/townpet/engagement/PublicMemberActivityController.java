package com.townpet.engagement;

import com.townpet.common.ModeratedContent;
import com.townpet.common.CurrentMember;
import com.townpet.member.api.MemberDirectory;
import com.townpet.publication.api.PublicationAccess;
import com.townpet.relationship.api.BlockDirectory;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import org.springframework.http.HttpStatus;
import org.springframework.lang.Nullable;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/members/{memberId}")
class PublicMemberActivityController {
  private final CommentRepository comments;
  private final ReactionRepository reactions;
  private final MemberDirectory members;
  private final PublicationAccess publications;
  private final List<ModeratedContent> contents;
  private final BlockDirectory blocks;

  PublicMemberActivityController(
      CommentRepository comments,
      ReactionRepository reactions,
      MemberDirectory members,
      PublicationAccess publications,
      List<ModeratedContent> contents,
      BlockDirectory blocks) {
    this.comments = comments;
    this.reactions = reactions;
    this.members = members;
    this.publications = publications;
    this.contents = contents;
    this.blocks = blocks;
  }

  @GetMapping("/comments")
  List<CommentResponse> comments(
      @CurrentMember UUID currentMemberId, @PathVariable UUID memberId) {
    requireVisibleMember(currentMemberId, memberId);
    // Members reach their own comments here even when others may not see them.
    if (!memberId.equals(currentMemberId) && !members.isPublicComments(memberId)) return List.of();
    List<CommentEntity> recent =
        comments.findTop100ByAuthorMemberIdAndLifecycleOrderByCreatedAtDescIdDesc(
            memberId, CommentLifecycle.ACTIVE);
    Set<CommentTarget> open = openTargets(recent);
    return recent.stream()
        .filter(comment -> open.contains(comment.getTarget()))
        .map(
            comment ->
                new CommentResponse(
                    comment.getId(),
                    comment.getPublicationId(),
                    comment.getTarget().path(),
                    comment.getBody(),
                    comment.getCreatedAt(),
                    comment.getVersion()))
        .toList();
  }

  private Set<CommentTarget> openTargets(List<CommentEntity> comments) {
    Set<CommentTarget> open = new HashSet<>();
    publications
        .findActiveIds(
            comments.stream()
                .flatMap(comment -> Stream.ofNullable(comment.getPublicationId()))
                .toList())
        .forEach(id -> open.add(CommentTarget.publication(id)));
    for (ModeratedContent content : contents) {
      List<UUID> ids =
          comments.stream()
              .map(CommentEntity::getTarget)
              .filter(target -> content.kind().equals(target.kind()))
              .map(CommentTarget::id)
              .distinct()
              .toList();
      content.publicIds(ids).forEach(id -> open.add(new CommentTarget(content.kind(), id)));
    }
    return open;
  }

  @GetMapping("/reactions")
  List<ReactionResponse> reactions(
      @CurrentMember UUID currentMemberId, @PathVariable UUID memberId) {
    requireVisibleMember(currentMemberId, memberId);
    if (!members.isPublicReactions(memberId)) return List.of();
    List<ReactionEntity> recent =
        reactions.findTop100ByAuthorMemberIdOrderByCreatedAtDescIdDesc(memberId);
    Map<UUID, String> titles =
        publications.findVisibleTitles(
            recent.stream().map(ReactionEntity::getPublicationId).toList(), currentMemberId);
    return recent.stream()
        .filter(reaction -> titles.containsKey(reaction.getPublicationId()))
        .map(
            reaction ->
                new ReactionResponse(
                    reaction.getPublicationId(),
                    titles.getOrDefault(reaction.getPublicationId(), ""),
                    reaction.getType().name(),
                    reaction.getCreatedAt()))
        .toList();
  }

  private void requireVisibleMember(UUID viewerId, UUID memberId) {
    if (!members.exists(memberId) || blocks.isBlocked(viewerId, memberId)) {
      throw new ResponseStatusException(HttpStatus.NOT_FOUND);
    }
  }

  record CommentResponse(
      UUID id,
      @Nullable UUID publicationId,
      String path,
      String body,
      Instant createdAt,
      long version) {}

  record ReactionResponse(UUID publicationId, String title, String type, Instant createdAt) {}
}
