package com.townpet.engagement;

import com.townpet.common.CurrentMember;
import com.townpet.common.MemberOnly;
import com.townpet.engagement.api.ContactPartners;
import com.townpet.member.api.MemberDirectory;
import com.townpet.relationship.api.ContactAgreement.Kind;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/contact-partners/{kind}/{id}")
class ContactPartnerController {
  private final ContactPartners partners;
  private final MemberDirectory members;

  ContactPartnerController(ContactPartners partners, MemberDirectory members) {
    this.partners = partners;
    this.members = members;
  }

  /** Members who commented on the post; for its author only. */
  @GetMapping
  @MemberOnly
  List<Candidate> candidates(
      @CurrentMember UUID member, @PathVariable Kind kind, @PathVariable UUID id) {
    List<UUID> found = partners.candidates(member, kind, id);
    Map<UUID, String> nicknames = members.nicknames(found);
    return found.stream()
        .map(candidate -> new Candidate(candidate, nicknames.getOrDefault(candidate, "회원")))
        .toList();
  }

  @PutMapping
  @MemberOnly
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void choose(
      @CurrentMember UUID member,
      @PathVariable Kind kind,
      @PathVariable UUID id,
      @Valid @RequestBody Choice choice) {
    partners.choose(member, kind, id, choice.memberId());
  }

  @DeleteMapping
  @MemberOnly
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void leave(@CurrentMember UUID member, @PathVariable Kind kind, @PathVariable UUID id) {
    partners.leave(member, kind, id);
  }

  record Candidate(UUID id, String nickname) {}

  record Choice(@NotNull UUID memberId) {}
}
