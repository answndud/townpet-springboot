package com.townpet.identity;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
class GuestStepUpService {
  private static final Pattern SCOPE = Pattern.compile("[A-Za-z0-9:_-]{1,80}");
  private final GuestAuthorRepository guests;
  private final GuestStepUpChallengeRepository challenges;
  private final Clock clock;
  private final PasswordEncoder passwords;

  GuestStepUpService(
      GuestAuthorRepository guests,
      GuestStepUpChallengeRepository challenges,
      PasswordEncoder passwords,
      Clock clock) {
    this.guests = guests;
    this.challenges = challenges;
    this.passwords = passwords;
    this.clock = clock;
  }

  @Transactional
  GuestAuthorEntity createGuest(String password) {
    validatePassword(password);
    return guests.save(new GuestAuthorEntity(passwords.encode(password), Instant.now(clock)));
  }

  @Transactional
  GuestAuthorEntity authenticate(UUID publicId, String password) {
    GuestAuthorEntity guest =
        guests
            .findByPublicId(publicId)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
    return authenticate(guest, password);
  }

  @Transactional
  GuestAuthorEntity authenticateByInternalId(UUID internalId, String password) {
    GuestAuthorEntity guest =
        guests.findById(internalId).orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
    // Comment passwords are verified per comment. Do not persist failed attempts or lock
    // this credential: anyone who can see a comment could otherwise lock its owner out.
    if (!passwords.matches(password, guest.getManagementPasswordHash())) {
      throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid guest credential");
    }
    return guest;
  }

  private GuestAuthorEntity authenticate(GuestAuthorEntity guest, String password) {
    Instant now = Instant.now(clock);
    if (guest.getLockedUntil() != null && guest.getLockedUntil().isAfter(now)) {
      throw new ResponseStatusException(
          HttpStatus.TOO_MANY_REQUESTS, "Guest credential is temporarily locked");
    }
    if (!passwords.matches(password, guest.getManagementPasswordHash())) {
      Instant lock = guest.getFailedAttempts() + 1 >= 5 ? now.plus(Duration.ofMinutes(10)) : null;
      guest.recordFailure(lock);
      guests.saveAndFlush(guest);
      throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid guest credential");
    }
    guest.clearFailures();
    return guests.saveAndFlush(guest);
  }

  @Transactional
  Challenge issue(UUID publicId, String scope, String password) {
    if (!SCOPE.matcher(scope).matches()) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid step-up scope");
    }
    GuestAuthorEntity guest =
        guests
            .findByPublicId(publicId)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
    Instant now = Instant.now(clock);
    if (guest.getLockedUntil() != null && guest.getLockedUntil().isAfter(now)) {
      throw new ResponseStatusException(
          HttpStatus.TOO_MANY_REQUESTS, "Guest credential is temporarily locked");
    }
    if (!passwords.matches(password, guest.getManagementPasswordHash())) {
      Instant lock = guest.getFailedAttempts() + 1 >= 5 ? now.plus(Duration.ofMinutes(10)) : null;
      guest.recordFailure(lock);
      guests.saveAndFlush(guest);
      throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid guest credential");
    }
    guest.clearFailures();
    String raw = SecureToken.create();
    Instant expiresAt = now.plus(Duration.ofMinutes(5));
    challenges.save(
        new GuestStepUpChallengeEntity(guest.getId(), scope, SecureToken.hash(raw), expiresAt, Instant.now(clock)));
    return new Challenge(scope, expiresAt, raw);
  }

  @Transactional
  String consume(String rawToken, String expectedScope) {
    GuestStepUpChallengeEntity challenge =
        challenges
            .findByTokenHashAndUsedAtIsNullAndExpiresAtAfter(
                SecureToken.hash(rawToken), Instant.now(clock))
            .orElseThrow(
                () ->
                    new ResponseStatusException(
                        HttpStatus.UNAUTHORIZED, "Invalid or expired step-up"));
    if (!challenge.getScope().equals(expectedScope)) {
      throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Step-up scope mismatch");
    }
    challenge.markUsed(Instant.now(clock));
    challenges.saveAndFlush(challenge);
    return challenge.getScope();
  }

  private static void validatePassword(String password) {
    if (password == null || password.length() < 8 || password.length() > 72) {
      throw new ResponseStatusException(
          HttpStatus.BAD_REQUEST, "Guest password must be 8 to 72 characters");
    }
    // BCrypt accepts at most 72 bytes, which multi-byte characters reach before 72 characters.
    if (password.getBytes(StandardCharsets.UTF_8).length > 72) {
      throw new ResponseStatusException(
          HttpStatus.BAD_REQUEST, "Guest password must be at most 72 bytes");
    }
  }

  record Challenge(String scope, Instant expiresAt, String rawToken) {}
}
