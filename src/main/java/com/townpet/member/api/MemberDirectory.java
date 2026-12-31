package com.townpet.member.api;

import com.townpet.member.MemberEntity;
import com.townpet.member.MemberPetRepository;
import com.townpet.member.MemberProfileEntity;
import com.townpet.member.MemberProfileRepository;
import com.townpet.member.MemberRepository;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Component
public class MemberDirectory {
  private final MemberRepository members;
  private final MemberProfileRepository profiles;
  private final MemberPetRepository pets;

  MemberDirectory(
      MemberRepository members, MemberProfileRepository profiles, MemberPetRepository pets) {
    this.members = members;
    this.profiles = profiles;
    this.pets = pets;
  }

  /** False for a member who deleted the account. */
  public boolean exists(UUID memberId) {
    return members.existsByIdAndDeletedAtIsNull(memberId);
  }

  /** Makes other transactions that lock the same member wait until this one ends. */
  @Transactional(propagation = Propagation.MANDATORY)
  public void lock(UUID memberId) {
    members.findLockedById(memberId);
  }

  public boolean isPublicPosts(UUID memberId) {
    return profiles
        .findByMemberId(memberId)
        .map(MemberProfileEntity::isShowPublicPosts)
        .orElse(true);
  }

  public boolean isPublicComments(UUID memberId) {
    return profiles
        .findByMemberId(memberId)
        .map(MemberProfileEntity::isShowPublicComments)
        .orElse(true);
  }

  public boolean isPublicReactions(UUID memberId) {
    return profiles
        .findByMemberId(memberId)
        .map(MemberProfileEntity::isShowPublicReactions)
        .orElse(true);
  }

  /** Display names for the given members; unknown members are left out. */
  public Map<UUID, String> nicknames(Collection<UUID> memberIds) {
    if (memberIds.isEmpty()) return Map.of();
    return members.findAllById(memberIds).stream()
        .collect(Collectors.toMap(member -> member.getId(), member -> member.getNickname()));
  }

  /** Members whose nickname contains the text, at most 200 of them. */
  public List<UUID> findIdsByNickname(String text) {
    return members
        .findTop200ByNicknameContainingIgnoreCaseOrderByCreatedAtDesc(text)
        .stream()
        .map(MemberEntity::getId)
        .toList();
  }

  public Optional<PublicProfile> findPublicProfile(UUID memberId) {
    return members
        .findById(memberId)
        .filter(member -> !member.isDeleted())
        .map(
            member -> {
              MemberProfileEntity profile = profiles.findByMemberId(memberId).orElse(null);
              List<Pet> memberPets =
                  pets.findAllByMemberIdOrderByCreatedAtAsc(memberId).stream()
                      .map(pet -> new Pet(pet.getId(), pet.getName(), pet.getSpecies()))
                      .toList();
              return new PublicProfile(
                  member.getId(),
                  member.getNickname(),
                  profile == null ? null : profile.getBio(),
                  profile == null ? null : profile.getNeighborhoodId(),
                  profile == null || profile.isShowPublicPosts(),
                  profile == null || profile.isShowPublicComments(),
                  profile == null || profile.isShowPublicPets(),
                  profile == null || profile.isShowPublicReactions(),
                  memberPets);
            });
  }

  public record PublicProfile(
      UUID id,
      String nickname,
      @Nullable String bio,
      @Nullable UUID neighborhoodId,
      boolean showPublicPosts,
      boolean showPublicComments,
      boolean showPublicPets,
      boolean showPublicReactions,
      List<Pet> pets) {}

  public record Pet(UUID id, String name, String species) {}
}
