package com.townpet.identity;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.session.security.web.authentication.SpringSessionRememberMeServices;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

/** Opens the session of someone who has just shown that the account is theirs. */
@Component
class SignInSession {
  /** Counted from the last visit. Moderators keep the short default. */
  private static final Duration MEMBER_SESSION = Duration.ofDays(14);

  private final CredentialRepository credentials;
  private final MemberUserDetailsService users;
  private final Duration moderatorSession;
  private final Clock clock;
  private final SecurityContextRepository securityContexts =
      new HttpSessionSecurityContextRepository();

  SignInSession(
      CredentialRepository credentials,
      MemberUserDetailsService users,
      @Value("${spring.session.timeout:30m}") Duration moderatorSession,
      Clock clock) {
    this.credentials = credentials;
    this.users = users;
    this.moderatorSession = moderatorSession;
    this.clock = clock;
  }

  /**
   * Signs in whoever opened a link from our mail. A suspended member reads why on the sign-in page
   * instead, and a moderator needs a second factor.
   */
  boolean openAfterLink(
      CredentialEntity credential, HttpServletRequest request, HttpServletResponse response) {
    UserDetails user = users.loadUserByUsername(credential.getEmail());
    if (!user.isEnabled() || !"MEMBER".equals(credential.getRole())) return false;
    var authentication =
        UsernamePasswordAuthenticationToken.authenticated(user, null, user.getAuthorities());
    authentication.eraseCredentials();
    open(credential, credential.getPasswordHash(), authentication, request, response);
    return true;
  }

  /**
   * Opens the session, unless the account changed after it was checked.
   *
   * @param passwordHash the one that the account had when it was checked
   * @return how long the session lasts without a visit
   */
  Duration open(
      CredentialEntity credential,
      @Nullable String passwordHash,
      Authentication authentication,
      HttpServletRequest request,
      HttpServletResponse response) {
    boolean moderator = "MODERATOR".equals(credential.getRole());
    Duration lifetime = moderator ? moderatorSession : MEMBER_SESSION;
    HttpSession session = request.getSession(true);
    session.setAttribute(MfaService.SESSION_VERIFIED_ATTRIBUTE, !moderator);
    session.setAttribute(
        ModeratorMfaFilter.SIGNED_IN_AT_ATTRIBUTE, Instant.now(clock).toEpochMilli());
    session.setMaxInactiveInterval((int) lifetime.toSeconds());
    // Spring Session then writes a cookie that outlives the browser window; the server ends it.
    if (!moderator) {
      request.setAttribute(SpringSessionRememberMeServices.REMEMBER_ME_LOGIN_ATTR, true);
    }
    request.changeSessionId();
    SecurityContext context = SecurityContextHolder.createEmptyContext();
    context.setAuthentication(authentication);
    SecurityContextHolder.setContext(context);
    securityContexts.saveContext(context, request, response);
    // The session is already stored (flush-mode: immediate). A sanction or password reset that
    // committed after the password check may have missed it, so check the credential once more.
    if (credentials
        .findByMemberId(credential.getMemberId())
        .filter(
            current ->
                !current.isSuspended(Instant.now(clock))
                    && current.getPasswordHash().equals(passwordHash))
        .isEmpty()) {
      SecurityContextHolder.clearContext();
      request.getSession().invalidate();
      throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid credentials");
    }
    return lifetime;
  }
}
