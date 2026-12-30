package com.townpet.identity;

import com.townpet.common.CurrentMember;
import com.townpet.common.MemberOnly;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.UUID;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** Lives beside sign-up because both follow the same nickname rules. */
@RestController
class NicknameController {
  private final RegistrationService registrations;

  NicknameController(RegistrationService registrations) {
    this.registrations = registrations;
  }

  @PutMapping("/api/v1/members/me/nickname")
  @MemberOnly
  Nickname change(@CurrentMember UUID memberId, @Valid @RequestBody NicknameRequest request) {
    return new Nickname(registrations.changeNickname(memberId, request.nickname()));
  }

  record NicknameRequest(@NotBlank @Size(max = 40) String nickname) {}

  record Nickname(String nickname) {}
}
