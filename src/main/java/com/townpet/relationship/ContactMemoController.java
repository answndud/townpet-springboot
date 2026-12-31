package com.townpet.relationship;

import com.townpet.common.CurrentMember;
import com.townpet.common.MemberOnly;
import com.townpet.member.api.PostingGuard;
import com.townpet.relationship.api.ContactAgreement;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/contact-memos/{kind}/{id}")
class ContactMemoController {
  private final ContactMemos memos;
  private final PostingGuard guard;

  ContactMemoController(ContactMemos memos, PostingGuard guard) {
    this.memos = memos;
    this.guard = guard;
  }

  @GetMapping
  @MemberOnly
  ContactMemos.Memo read(
      @CurrentMember UUID member, @PathVariable ContactAgreement.Kind kind, @PathVariable UUID id) {
    return memos.read(member, kind, id);
  }

  @PutMapping
  @MemberOnly
  ContactMemos.Memo write(
      @CurrentMember UUID member,
      @PathVariable ContactAgreement.Kind kind,
      @PathVariable UUID id,
      @Valid @RequestBody Request request) {
    guard.respond(member, request.body());
    return memos.write(member, kind, id, request.body().trim(), request.version());
  }

  record Request(@NotNull @Size(max = 1000) String body, @NotNull @Min(0) Long version) {}
}
