package com.townpet.identity;

interface AccountTokenDelivery {
  void deliver(AccountTokenPurpose purpose, String recipient, String rawToken);
}

enum AccountTokenPurpose {
  PASSWORD_RESET,
  EMAIL_VERIFICATION,
  /** Carries no token: someone signed up with the address of an existing account. */
  ALREADY_REGISTERED
}
