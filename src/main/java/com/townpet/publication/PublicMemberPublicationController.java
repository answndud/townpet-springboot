package com.townpet.publication;

import com.townpet.common.CurrentMember;
import com.townpet.member.api.MemberDirectory;
import com.townpet.relationship.api.BlockDirectory;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/members/{memberId}/publications")
class PublicMemberPublicationController {
  /** The public profile shows the latest posts only. */
  private static final int PROFILE_LIMIT = 100;

  private final PublicationRepository publications;
  private final MemberDirectory members;
  private final BlockDirectory blocks;

  PublicMemberPublicationController(
      PublicationRepository publications, MemberDirectory members, BlockDirectory blocks) {
    this.publications = publications;
    this.members = members;
    this.blocks = blocks;
  }

  @GetMapping
  List<Response> list(@CurrentMember UUID currentMemberId, @PathVariable UUID memberId) {
    if (!members.exists(memberId) || blocks.isBlockedEitherWay(currentMemberId, memberId)) {
      throw new ResponseStatusException(HttpStatus.NOT_FOUND);
    }
    if (!members.isPublicPosts(memberId)) return List.of();
    return publications
        .findAuthorPage(memberId, PublicationLifecycle.ACTIVE, PageRequest.of(0, PROFILE_LIMIT))
        .stream()
        .map(PublicMemberPublicationController::response)
        .toList();
  }

  private static Response response(PublicationEntity publication) {
    return new Response(
        publication.getId(),
        publication.getTitle(),
        publication.getBody(),
        publication.getCreatedAt(),
        publication.getUpdatedAt());
  }

  record Response(
      UUID id,
      String title,
      String body,
      Instant createdAt,
      Instant updatedAt) {}
}
