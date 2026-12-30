package com.townpet.identity;

import java.time.Clock;
import java.time.Instant;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

@Service
public class MemberUserDetailsService implements UserDetailsService {
  private final CredentialRepository credentials;
  private final boolean demoDataEnabled;
  private final Clock clock;

  public MemberUserDetailsService(
      CredentialRepository credentials,
      @Value("${townpet.demo-data.enabled:false}") boolean demoDataEnabled,
      Clock clock) {
    this.clock = clock;
    this.credentials = credentials;
    this.demoDataEnabled = demoDataEnabled;
  }

  @Override
  public UserDetails loadUserByUsername(String username) throws UsernameNotFoundException {
    CredentialEntity credential =
        credentials
            .findByEmailIgnoreCase(username)
            .orElseThrow(() -> new UsernameNotFoundException("Invalid credentials"));
    if (!demoDataEnabled
        && username.toLowerCase(java.util.Locale.ROOT).endsWith("@townpet.local")) {
      throw new UsernameNotFoundException("Demo credentials are disabled");
    }
    return User.withUsername(credential.getMemberId().toString())
        .password(credential.getPasswordHash())
        .disabled(credential.isSuspended(Instant.now(clock)) || !credential.isEmailVerified())
        .roles(credential.getRole())
        .build();
  }
}
