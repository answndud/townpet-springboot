package com.townpet.identity;

import com.townpet.common.ClientAddress;
import com.townpet.common.RequestRateLimiter;
import com.townpet.operations.api.PolicyConsents;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.time.Duration;
import java.util.Locale;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth/registrations")
class RegistrationController {
  private final RegistrationService registrations;
  private final RequestRateLimiter rateLimiter;
  private final ClientAddress clientAddress;

  RegistrationController(
      RegistrationService registrations,
      RequestRateLimiter rateLimiter,
      ClientAddress clientAddress) {
    this.registrations = registrations;
    this.rateLimiter = rateLimiter;
    this.clientAddress = clientAddress;
  }

  @PostMapping
  ResponseEntity<Void> register(
      @Valid @RequestBody RegistrationRequest request, HttpServletRequest httpRequest) {
    String address = clientAddress.resolve(httpRequest);
    rateLimiter.requireCapacity(
        "registration-ip", address, 30, Duration.ofHours(1));
    rateLimiter.requireCapacity("registration-global", "all", 60, Duration.ofMinutes(1));
    rateLimiter.requireCapacity(
        "registration-email",
        request.email().trim().toLowerCase(Locale.ROOT),
        5,
        Duration.ofHours(1));
    registrations.register(
        address,
        request.email(),
        request.password(),
        request.nickname(),
        new PolicyConsents.Versions(request.termsVersion(), request.privacyVersion()));
    return ResponseEntity.accepted().build();
  }

  record RegistrationRequest(
      @NotBlank @Email @Size(max = 320) String email,
      @NotBlank @Size(min = 10, max = 72) String password,
      @NotBlank @Size(max = 40) String nickname,
      @AssertTrue boolean agreed,
      @Positive int termsVersion,
      @Positive int privacyVersion) {}
}
