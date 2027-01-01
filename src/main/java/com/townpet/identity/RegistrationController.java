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
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth/registrations")
class RegistrationController {
  /** Only says "the browser that signed up", and only to the page that the email links to. */
  static final String BROWSER_COOKIE = "TOWNPET_SIGN_UP";

  private final RegistrationService registrations;
  private final RequestRateLimiter rateLimiter;
  private final ClientAddress clientAddress;
  private final boolean secureCookies;

  RegistrationController(
      RegistrationService registrations,
      RequestRateLimiter rateLimiter,
      ClientAddress clientAddress,
      @Value("${townpet.security.secure-cookies:false}") boolean secureCookies) {
    this.secureCookies = secureCookies;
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
        AccountMailLimitException.accountKey(request.email()),
        5,
        Duration.ofHours(1));
    String browser = SecureToken.create();
    registrations.register(
        address,
        SecureToken.hash(browser),
        request.email(),
        request.password(),
        request.nickname(),
        new PolicyConsents.Versions(request.termsVersion(), request.privacyVersion()));
    // Also for an address that has an account, so that the answers stay the same.
    return ResponseEntity.accepted()
        .header(
            HttpHeaders.SET_COOKIE,
            ResponseCookie.from(BROWSER_COOKIE, browser)
                .path("/api/v1/auth/email-verifications")
                .maxAge(Duration.ofDays(1))
                .secure(secureCookies)
                .httpOnly(true)
                .sameSite("Lax")
                .build()
                .toString())
        .build();
  }

  record RegistrationRequest(
      @NotBlank @Email @Size(max = 320) String email,
      @NotBlank @Size(min = 10, max = 72) String password,
      @NotBlank @Size(max = 40) String nickname,
      @AssertTrue boolean agreed,
      @Positive int termsVersion,
      @Positive int privacyVersion) {}
}
