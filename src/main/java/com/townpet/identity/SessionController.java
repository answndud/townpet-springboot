package com.townpet.identity;

import com.townpet.common.ClientAddress;
import com.townpet.common.DomainProblemException;
import com.townpet.common.RequestRateLimiter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/auth")
public class SessionController {
  private final AuthenticationManager authenticationManager;
  private final CredentialRepository credentials;
  private final boolean secureCookies;
  private final RequestRateLimiter rateLimiter;
  private final ClientAddress clientAddress;
  private final ModeratorSignInFailures failures;
  private final ModeratorAlerts alerts;
  private final SignInSession sessions;
  private final MfaService mfa;
  private final Clock clock;
  private final PasswordEncoder passwords;
  private final String unknownHash;

  public SessionController(
      AuthenticationManager authenticationManager,
      CredentialRepository credentials,
      @Value("${townpet.security.secure-cookies:false}") boolean secureCookies,
      RequestRateLimiter rateLimiter,
      ClientAddress clientAddress,
      SignInSession sessions,
      MfaService mfa,
      Clock clock,
      PasswordEncoder passwords,
      ModeratorSignInFailures failures,
      ModeratorAlerts alerts) {
    this.alerts = alerts;
    this.failures = failures;
    this.passwords = passwords;
    this.unknownHash = passwords.encode(SecureToken.create());
    this.authenticationManager = authenticationManager;
    this.credentials = credentials;
    this.secureCookies = secureCookies;
    this.rateLimiter = rateLimiter;
    this.clientAddress = clientAddress;
    this.sessions = sessions;
    this.mfa = mfa;
    this.clock = clock;
  }

  @GetMapping("/csrf")
  CsrfResponse csrf(CsrfToken token, HttpServletResponse response) {
    response.addHeader(
        HttpHeaders.SET_COOKIE,
        ResponseCookie.from("XSRF-TOKEN", token.getToken())
            .path("/")
            .secure(secureCookies)
            .httpOnly(false)
            .sameSite("Lax")
            .build()
            .toString());
    return new CsrfResponse(token.getToken());
  }

  @PostMapping("/sessions")
  ResponseEntity<SessionResponse> createSession(
      @Valid @RequestBody CreateSessionRequest request,
      HttpServletRequest httpRequest,
      HttpServletResponse httpResponse) {
    String caller = clientAddress.resolve(httpRequest);
    rateLimiter.requireCapacity("login", caller, 30, Duration.ofMinutes(1));
    String email = request.email().trim();
    String account = AccountMailLimitException.accountKey(email);
    // First per address, so that one caller cannot use up the account's attempts and lock out its
    // owner. The second limit stops guessing from many addresses.
    rateLimiter.requireCapacity(
        "login-account", account + "|" + caller, 10, Duration.ofMinutes(5));
    rateLimiter.requireCapacity("login-account-all", account, 100, Duration.ofMinutes(5));
    // Read before the password check, so a password change during the login shows up below.
    String passwordHash =
        credentials.findByEmailIgnoreCase(email).map(CredentialEntity::getPasswordHash).orElse(null);
    Authentication authentication;
    try {
      authentication =
          authenticationManager.authenticate(
              UsernamePasswordAuthenticationToken.unauthenticated(email, request.password()));
    } catch (AuthenticationException exception) {
      credentials
          .findByEmailIgnoreCase(email)
          .ifPresent(credential -> failures.record(credential, "LOGIN_FAILED"));
      explainRefusal(email, request.password());
      throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid credentials");
    }

    CredentialEntity credential =
        credentials
            .findByEmailIgnoreCase(email)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
    UUID memberId = credential.getMemberId();
    String role = credential.getRole();
    boolean moderator = "MODERATOR".equals(role);
    Duration lifetime =
        sessions.open(credential, passwordHash, authentication, httpRequest, httpResponse);

    if (moderator) alerts.send(memberId, "운영자 계정의 비밀번호로 로그인했습니다");
    return ResponseEntity.status(HttpStatus.CREATED)
        .body(
            new SessionResponse(
                memberId,
                Instant.now(clock).plus(lifetime),
                role,
                moderator,
                moderator && mfa.isEnabled(memberId)));
  }

  /** Only someone who knows the password learns that the account is suspended or not verified. */
  private void explainRefusal(String email, String password) {
    CredentialEntity credential = credentials.findByEmailIgnoreCase(email).orElse(null);
    // Checked for every address, so that the time it takes does not tell which ones have an account.
    boolean known =
        passwords.matches(
            password, credential == null ? unknownHash : credential.getPasswordHash());
    if (credential == null || !known) return;
    if (credential.isSuspended(Instant.now(clock))) throw new AccountSuspendedException(credential);
    if (!credential.isEmailVerified()) throw new EmailNotVerifiedException();
  }

  @DeleteMapping("/sessions/current")
  ResponseEntity<Void> deleteCurrentSession(HttpServletRequest request) {
    SecurityContextHolder.clearContext();
    if (request.getSession(false) != null) {
      request.getSession(false).invalidate();
    }
    return ResponseEntity.noContent().build();
  }

  record CreateSessionRequest(
      @NotBlank @Email @Size(max = 320) String email,
      @NotBlank @Size(min = 8, max = 72) String password) {}

  record SessionResponse(
      UUID memberId, Instant expiresAt, String role, boolean mfaRequired, boolean mfaEnrolled) {}

  record CsrfResponse(String token) {}
}

final class EmailNotVerifiedException extends DomainProblemException {
  EmailNotVerifiedException() {
    super(HttpStatus.UNAUTHORIZED, "EMAIL_NOT_VERIFIED");
  }
}

final class AccountSuspendedException extends DomainProblemException {
  private final transient Map<String, Object> properties = new HashMap<>();

  AccountSuspendedException(CredentialEntity credential) {
    super(HttpStatus.UNAUTHORIZED, "ACCOUNT_SUSPENDED");
    if (credential.getSuspendedUntil() != null) {
      properties.put("suspendedUntil", credential.getSuspendedUntil().toString());
    }
    if (credential.getSuspensionReason() != null) {
      properties.put("suspensionReason", credential.getSuspensionReason());
    }
  }

  @Override
  public Map<String, Object> properties() {
    return properties;
  }
}
