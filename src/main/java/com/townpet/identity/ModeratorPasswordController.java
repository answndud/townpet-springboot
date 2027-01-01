package com.townpet.identity;

import com.townpet.common.CurrentMember;
import com.townpet.common.RequestRateLimiter;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Duration;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Under /api/admin, so that it also needs a session that has passed the second factor. */
@RestController
class ModeratorPasswordController {
  private final PasswordResetService passwords;
  private final RequestRateLimiter rateLimiter;
  private final CredentialRepository credentials;
  private final ModeratorSignInFailures failures;

  ModeratorPasswordController(
      PasswordResetService passwords,
      RequestRateLimiter rateLimiter,
      CredentialRepository credentials,
      ModeratorSignInFailures failures) {
    this.credentials = credentials;
    this.failures = failures;
    this.passwords = passwords;
    this.rateLimiter = rateLimiter;
  }

  @PutMapping("/api/admin/password")
  @PreAuthorize("hasRole('MODERATOR')")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void change(
      @CurrentMember UUID memberId,
      @Valid @RequestBody ChangeRequest request,
      HttpSession session) {
    rateLimiter.requireCapacity(
        "password-change", memberId.toString(), 10, Duration.ofMinutes(15));
    failures.requireSecondFactorCapacity(memberId);
    try {
      passwords.changeModerator(
          memberId,
          request.currentPassword(),
          request.newPassword(),
          request.code(),
          session.getId());
    } catch (MfaCodeInvalidException exception) {
      credentials
          .findByMemberId(memberId)
          .ifPresent(credential -> failures.record(credential, "MFA_FAILED"));
      throw exception;
    }
  }

  record ChangeRequest(
      @NotBlank @Size(max = 72) String currentPassword,
      @NotBlank @Size(max = 72) String newPassword,
      @NotBlank @Pattern(regexp = "^\\d{6}$") String code) {}
}
