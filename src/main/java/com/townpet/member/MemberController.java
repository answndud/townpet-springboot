package com.townpet.member;

import com.townpet.catalog.api.AnimalInterestCatalog;
import com.townpet.common.CurrentMember;
import com.townpet.common.MemberOnly;
import com.townpet.member.api.PostingGuard;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.lang.Nullable;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/members")
public class MemberController {
  private final PostingGuard guard;
  private final MemberRepository members;
  private final MemberProfileRepository profiles;
  private final MemberPetRepository pets;
  private final Clock clock;

  public MemberController(
      MemberRepository members, MemberProfileRepository profiles, MemberPetRepository pets,
      Clock clock,
      PostingGuard guard) {
    this.guard = guard;
    this.members = members;
    this.profiles = profiles;
    this.pets = pets;
    this.clock = clock;
  }

  @GetMapping("/me")
  MemberResponse getCurrentMember(
      @AuthenticationPrincipal UserDetails principal, @CurrentMember UUID currentMemberId) {
    MemberEntity member = findMember(currentMemberId);
    MemberProfileEntity profile = profiles.findByMemberId(member.getId()).orElse(null);
    return toResponse(
        principal, member, profile, pets.findAllByMemberIdOrderByCreatedAtAsc(member.getId()));
  }

  @PutMapping("/me/onboarding")
  @MemberOnly
  @Transactional
  MemberResponse updateOnboarding(
      @AuthenticationPrincipal UserDetails principal,
      @CurrentMember UUID currentMemberId,
      @Valid @RequestBody OnboardingRequest request) {
    MemberEntity member = findMember(currentMemberId);
    if (!request.pets().stream().allMatch(pet -> isKnownSpecies(pet.species()))) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown species");
    }
    Optional<MemberProfileEntity> saved = profiles.findByMemberId(member.getId());
    checkBio(currentMemberId, request.bio(), saved);
    MemberProfileEntity profile =
        saved
            .map(
                existing -> {
                  existing.update(request.bio(), request.neighborhoodId(), Instant.now(clock));
                  return existing;
                })
            .orElseGet(
                () ->
                    new MemberProfileEntity(
                        member.getId(), request.bio(), request.neighborhoodId(), Instant.now(clock)));
    profiles.save(profile);
    pets.deleteAllByMemberId(member.getId());
    List<MemberPetEntity> savedPets =
        request.pets().stream()
            .map(
                pet ->
                    new MemberPetEntity(
                        UUID.randomUUID(), member.getId(), pet.name(), pet.species(), Instant.now(clock)))
            .toList();
    pets.saveAll(savedPets);
    return toResponse(principal, member, profile, savedPets);
  }

  @PutMapping("/me/profile")
  @MemberOnly
  @Transactional
  MemberResponse updateProfile(
      @AuthenticationPrincipal UserDetails principal,
      @CurrentMember UUID currentMemberId,
      @Valid @RequestBody ProfileUpdateRequest request) {
    MemberEntity member = findMember(currentMemberId);
    Optional<MemberProfileEntity> saved = profiles.findByMemberId(member.getId());
    checkBio(currentMemberId, request.bio(), saved);
    MemberProfileEntity profile =
        saved
            .map(
                existing -> {
                  applyVisibility(existing, request);
                  if (request.bio() != null)
                    existing.update(request.bio(), existing.getNeighborhoodId(), Instant.now(clock));
                  return existing;
                })
            .orElseGet(
                () -> {
                  MemberProfileEntity created =
                      new MemberProfileEntity(member.getId(), request.bio(), null, Instant.now(clock));
                  applyVisibility(created, request);
                  return created;
                });
    profiles.save(profile);
    return toResponse(
        principal, member, profile, pets.findAllByMemberIdOrderByCreatedAtAsc(member.getId()));
  }

  /** An unchanged one passes: a word banned later must not keep the other settings from changing. */
  private void checkBio(
      UUID memberId, @Nullable String bio, Optional<MemberProfileEntity> saved) {
    String current = saved.map(MemberProfileEntity::getBio).orElse(null);
    if (bio != null && !bio.equals(current == null ? "" : current)) guard.edit(memberId, bio);
  }

  /** Settings missing from the request keep their current value, so none becomes public by omission. */
  private void applyVisibility(MemberProfileEntity profile, ProfileUpdateRequest request) {
    profile.updateVisibility(
        orCurrent(request.showPublicPosts(), profile.isShowPublicPosts()),
        orCurrent(request.showPublicComments(), profile.isShowPublicComments()),
        orCurrent(request.showPublicPets(), profile.isShowPublicPets()),
        orCurrent(request.showPublicReactions(), profile.isShowPublicReactions()),
        Instant.now(clock));
  }

  /** The animal boards, and OTHER, which pets saved before the boards' list was used may have. */
  private static boolean isKnownSpecies(String species) {
    return species.equals("OTHER") || AnimalInterestCatalog.codes().contains(species);
  }

  private static boolean orCurrent(@Nullable Boolean requested, boolean current) {
    return requested == null ? current : requested;
  }

  private MemberEntity findMember(UUID memberId) {
    return members
        .findById(memberId)
        .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
  }

  private static MemberResponse toResponse(
      UserDetails principal,
      MemberEntity member,
      @Nullable MemberProfileEntity profile,
      List<MemberPetEntity> pets) {
    return new MemberResponse(
        member.getId(),
        member.getNickname(),
        role(principal),
        profile == null ? null : profile.getBio(),
        profile == null ? null : profile.getNeighborhoodId(),
        profile == null || profile.isShowPublicPosts(),
        profile == null || profile.isShowPublicComments(),
        profile == null || profile.isShowPublicPets(),
        profile == null || profile.isShowPublicReactions(),
        pets.stream()
            .map(pet -> new PetResponse(pet.getId(), pet.getName(), pet.getSpecies()))
            .toList());
  }

  private static String role(UserDetails principal) {
    return principal.getAuthorities().stream()
        .map(org.springframework.security.core.GrantedAuthority::getAuthority)
        .filter(authority -> authority.startsWith("ROLE_"))
        .map(authority -> authority.substring("ROLE_".length()))
        .findFirst()
        .orElse("MEMBER");
  }

  record OnboardingRequest(
      @Size(max = 500) String bio,
      @Nullable UUID neighborhoodId,
      @Size(max = 10) List<@Valid PetRequest> pets) {
    OnboardingRequest {
      pets = pets == null ? List.of() : List.copyOf(pets);
    }
  }

  record ProfileUpdateRequest(
      @Size(max = 500) String bio,
      @Nullable Boolean showPublicPosts,
      @Nullable Boolean showPublicComments,
      @Nullable Boolean showPublicPets,
      @Nullable Boolean showPublicReactions) {}

  record PetRequest(
      @NotBlank @Size(max = 40) String name, @NotBlank @Size(max = 20) String species) {}

  record MemberResponse(
      UUID id,
      String nickname,
      String role,
      @Nullable String bio,
      @Nullable UUID neighborhoodId,
      boolean showPublicPosts,
      boolean showPublicComments,
      boolean showPublicPets,
      boolean showPublicReactions,
      List<PetResponse> pets) {}

  record PetResponse(UUID id, String name, String species) {}
}
