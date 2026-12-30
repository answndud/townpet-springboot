package com.townpet.identity;

import com.townpet.common.CurrentMember;
import com.townpet.common.MemberOnly;
import com.townpet.common.RequestRateLimiter;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Duration;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
class PasswordChangeController {
  private final PasswordResetService passwords;
  private final RequestRateLimiter rateLimiter;

  PasswordChangeController(PasswordResetService passwords, RequestRateLimiter rateLimiter) {
    this.passwords = passwords;
    this.rateLimiter = rateLimiter;
  }

  @PutMapping("/api/v1/auth/password")
  @MemberOnly
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void change(
      @CurrentMember UUID memberId,
      @Valid @RequestBody PasswordChangeRequest request,
      HttpSession session) {
    rateLimiter.requireCapacity(
        "password-change", memberId.toString(), 10, Duration.ofMinutes(15));
    passwords.change(
        memberId, request.currentPassword(), request.newPassword(), session.getId());
  }

  record PasswordChangeRequest(
      @NotBlank @Size(max = 72) String currentPassword,
      @NotBlank @Size(min = 10, max = 72) String newPassword) {}
}
