package com.townpet.relationship;

import com.townpet.common.CurrentMember;
import com.townpet.member.api.MemberDirectory;
import com.townpet.member.api.MemberDirectory.PublicProfile;
import com.townpet.relationship.api.BlockDirectory;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.lang.Nullable;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/users/{memberId}/profile-summary")
class LegacyMemberProfileController {
  private final MemberDirectory members;
  private final BlockDirectory blocks;

  LegacyMemberProfileController(MemberDirectory members, BlockDirectory blocks) {
    this.members = members;
    this.blocks = blocks;
  }

  @GetMapping
  ProfileSummary get(
      @CurrentMember(required = false) @Nullable UUID currentMemberId,
      @PathVariable UUID memberId) {
    if (currentMemberId != null && blocks.isBlockedEitherWay(currentMemberId, memberId)) {
      throw new ResponseStatusException(HttpStatus.NOT_FOUND);
    }
    PublicProfile profile =
        members
            .findPublicProfile(memberId)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    List<PetSummary> pets =
        profile.showPublicPets()
            ? profile.pets().stream().map(pet -> new PetSummary(pet.name(), pet.species())).toList()
            : List.of();
    return new ProfileSummary(
        profile.id(), profile.nickname(), profile.bio(), profile.neighborhoodId(), pets);
  }

  record ProfileSummary(
      UUID id,
      String nickname,
      @Nullable String bio,
      @Nullable UUID neighborhoodId,
      List<PetSummary> pets) {}

  record PetSummary(String name, String species) {}
}
