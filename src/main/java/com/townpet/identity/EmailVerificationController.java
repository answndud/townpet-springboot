package com.townpet.identity;

import com.townpet.common.ClientAddress;
import com.townpet.common.RequestRateLimiter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Duration;
import org.jspecify.annotations.Nullable;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth/email-verifications")
public class EmailVerificationController {
  private final EmailVerificationService verifications;
  private final RequestRateLimiter rateLimiter;
  private final ClientAddress clientAddress;
  private final MemberUserDetailsService users;
  private final SignInSession sessions;

  public EmailVerificationController(
      EmailVerificationService verifications,
      RequestRateLimiter rateLimiter,
      ClientAddress clientAddress,
      MemberUserDetailsService users,
      SignInSession sessions) {
    this.users = users;
    this.sessions = sessions;
    this.verifications = verifications;
    this.rateLimiter = rateLimiter;
    this.clientAddress = clientAddress;
  }

  @PostMapping
  ResponseEntity<Void> request(
      @Valid @RequestBody VerificationRequest request, HttpServletRequest httpRequest) {
    String caller = clientAddress.resolve(httpRequest);
    rateLimiter.requireCapacity(
        "email-verification-ip", caller, 30, Duration.ofMinutes(1));
    rateLimiter.requireCapacity("email-verification-global", "all", 300, Duration.ofMinutes(1));
    AccountMailLimitException.requireCapacity(
        rateLimiter, "email-verification-address", request.email(), caller);
    verifications.request(request.email());
    return ResponseEntity.accepted().build();
  }

  /** Also signs the new member in, because the link or the password has just shown who it is. */
  @PostMapping("/confirmations")
  ConfirmationResponse confirm(
      @Valid @RequestBody VerificationConfirmation request,
      @CookieValue(name = RegistrationController.BROWSER_COOKIE, required = false)
          @Nullable String browser,
      HttpServletRequest httpRequest,
      HttpServletResponse httpResponse) {
    rateLimiter.requireCapacity(
        "email-confirmation-ip",
        clientAddress.resolve(httpRequest),
        30,
        Duration.ofMinutes(1));
    if (request.password() != null) {
      rateLimiter.requireCapacity(
          "email-confirmation-link", request.token(), 10, Duration.ofHours(1));
    }
    CredentialEntity credential =
        verifications.confirm(request.token(), request.password(), browser);
    UserDetails user = users.loadUserByUsername(credential.getEmail());
    // A suspended member reads why on the sign-in page, and a moderator needs a second factor.
    if (!user.isEnabled() || !"MEMBER".equals(credential.getRole())) {
      return new ConfirmationResponse(false);
    }
    var authentication =
        UsernamePasswordAuthenticationToken.authenticated(user, null, user.getAuthorities());
    authentication.eraseCredentials();
    sessions.open(
        credential, credential.getPasswordHash(), authentication, httpRequest, httpResponse);
    return new ConfirmationResponse(true);
  }

  record VerificationRequest(@NotBlank @Email @Size(max = 320) String email) {}

  record VerificationConfirmation(
      @NotBlank @Size(min = 32, max = 128) String token, @Nullable @Size(max = 72) String password) {}

  record ConfirmationResponse(boolean signedIn) {}
}
