package com.townpet.identity;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import org.springframework.lang.Nullable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.CredentialsExpiredException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.UriUtils;

/**
 * Blocks moderator operational surfaces until the current session completes MFA, and ends a
 * moderator's session after {@link #LIFETIME}, however busy it is.
 */
@Component
final class ModeratorMfaFilter extends OncePerRequestFilter {
  static final String SIGNED_IN_AT_ATTRIBUTE = "TOWNPET_SIGNED_IN_AT";
  private static final Duration LIFETIME = Duration.ofHours(12);

  private final StableSecurityProblemHandlers securityProblems;
  private final Clock clock;

  ModeratorMfaFilter(StableSecurityProblemHandlers securityProblems, Clock clock) {
    this.clock = clock;
    this.securityProblems = securityProblems;
  }

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
      throws ServletException, IOException {
    Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
    var session = request.getSession(false);
    if (session != null && isModerator(authentication) && isOver(session)) {
      session.invalidate();
      SecurityContextHolder.clearContext();
      securityProblems.commence(
          request, response, new CredentialsExpiredException("The moderator session is over"));
      return;
    }
    if (isModerator(authentication)
        && isProtectedSurface(request)
        && !Boolean.TRUE.equals(
            session == null ? null : session.getAttribute(MfaService.SESSION_VERIFIED_ATTRIBUTE))) {
      securityProblems.handle(request, response, new AccessDeniedException("MFA is required"));
      return;
    }
    filterChain.doFilter(request, response);
  }

  private boolean isOver(HttpSession session) {
    // A session from before this attribute existed counts from its creation.
    long signedInAt =
        session.getAttribute(SIGNED_IN_AT_ATTRIBUTE) instanceof Long time
            ? time
            : session.getCreationTime();
    return !Instant.now(clock).isBefore(Instant.ofEpochMilli(signedInAt).plus(LIFETIME));
  }

  private static boolean isModerator(@Nullable Authentication authentication) {
    return authentication != null
        && authentication.isAuthenticated()
        && authentication.getAuthorities().stream()
            .anyMatch(authority -> "ROLE_MODERATOR".equals(authority.getAuthority()));
  }

  private static boolean isProtectedSurface(HttpServletRequest request) {
    // Routing matches the decoded path, so "/api/%61dmin" must be recognized as "/api/admin" too.
    String path = UriUtils.decode(request.getRequestURI(), StandardCharsets.UTF_8);
    if (path.startsWith("/api/v1/auth/mfa/")) return false;
    if (isAtOrUnder(path, "/api/v1/operations")) {
      return !("POST".equalsIgnoreCase(request.getMethod())
          && "/api/v1/operations/web-vitals".equals(path));
    }
    return isAtOrUnder(path, "/api/admin")
        || isAtOrUnder(path, "/api/reports")
        || isAtOrUnder(path, "/api/v1/trust-reports")
        || isAtOrUnder(path, "/actuator/metrics")
        || "/api/ops/web-vitals/summary".equals(path);
  }

  private static boolean isAtOrUnder(String path, String base) {
    return path.equals(base) || path.startsWith(base + "/");
  }
}
