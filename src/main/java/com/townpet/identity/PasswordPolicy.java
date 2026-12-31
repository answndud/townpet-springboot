package com.townpet.identity;

import com.townpet.common.DomainProblemException;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.http.HttpStatus;

/** The rules a member password must meet, at sign-up and when it is reset. */
final class PasswordPolicy {
  private static final Pattern STRONG_PASSWORD =
      Pattern.compile(
          "^(?=.*[a-z])(?=.*[A-Z])(?=.*\\d)(?=.*[^A-Za-z0-9])(?!.*(.)\\1{3,}).{10,72}$");
  private static final Set<String> COMMON_PASSWORDS =
      Set.of(
          "12345678",
          "123456789",
          "1234567890",
          "password",
          "password1",
          "password123",
          "qwerty123",
          "asdf1234",
          "letmein",
          "11111111",
          "00000000",
          "admin1234");

  private PasswordPolicy() {}

  static void validate(String password) {
    if (!STRONG_PASSWORD.matcher(password).matches()
        || COMMON_PASSWORDS.contains(password.trim().toLowerCase(Locale.ROOT))) {
      throw new PasswordNotAllowedException();
    }
    requireBcryptLength(password);
  }

  /** A moderator needs a longer password, and then the kinds of characters matter less. */
  static void validateModerator(String password) {
    if (password.length() < 16 || password.chars().distinct().count() < 6) {
      throw new PasswordNotAllowedException();
    }
    requireBcryptLength(password);
  }

  // BCrypt accepts at most 72 bytes, which multi-byte characters reach before 72 characters.
  private static void requireBcryptLength(String password) {
    if (password.getBytes(StandardCharsets.UTF_8).length > 72) {
      throw new PasswordNotAllowedException();
    }
  }
}

final class PasswordNotAllowedException extends DomainProblemException {
  PasswordNotAllowedException() {
    super(HttpStatus.BAD_REQUEST, "PASSWORD_NOT_ALLOWED");
  }
}

/** The link of a verification or reset email was used already, or an hour has passed. */
final class AccountLinkExpiredException extends DomainProblemException {
  AccountLinkExpiredException() {
    super(HttpStatus.BAD_REQUEST, "ACCOUNT_LINK_EXPIRED");
  }
}
