package com.townpet.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItems;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.townpet.support.PostgresSpringTest;
import jakarta.servlet.http.Cookie;
import java.util.List;
import java.util.Objects;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@PostgresSpringTest
class ModeratorSignInFailureTest {
  private static final String MODERATOR = "demo-moderator@townpet.local";
  private static final String PASSWORD = "townpet-demo-123!";

  @Autowired MockMvc mockMvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired CredentialRepository credentials;
  @Autowired ModeratorSignInFailures failures;

  @Test
  void failuresOnAModeratorAccountAreShownAsOneLineADay() throws Exception {
    login(MODERATOR, "wrong-password-1").andExpect(status().isUnauthorized());
    login(MODERATOR, "wrong-password-2").andExpect(status().isUnauthorized());
    login("demo-member-1@townpet.local", "wrong-password-1").andExpect(status().isUnauthorized());
    login("nobody@example.com", "wrong-password-1").andExpect(status().isUnauthorized());
    assertThat(failed()).containsExactly("LOGIN_FAILED", "LOGIN_FAILED");

    Cookie session =
        Objects.requireNonNull(
            login(MODERATOR, PASSWORD)
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getCookie("SESSION"));
    MfaTestSupport.completeEnrollment(mockMvc, session);
    send("/api/v1/auth/mfa/verify", "{\"code\":\"000000\"}", session)
        .andExpect(status().isUnauthorized());
    send("/api/v1/auth/mfa/recovery", "{\"code\":\"AAAAAAAAAAAAAAAA\"}", session)
        .andExpect(status().isUnauthorized());
    assertThat(failed())
        .containsExactly("LOGIN_FAILED", "LOGIN_FAILED", "MFA_FAILED", "MFA_RECOVERY_FAILED");

    // Someone who keeps failing fills neither the table nor the list.
    CredentialEntity moderator = credentials.findByEmailIgnoreCase(MODERATOR).orElseThrow();
    for (int index = 0; index < ModeratorSignInFailures.DAILY_LIMIT + 20; index++)
      failures.record(moderator, "LOGIN_FAILED");
    assertThat(failed()).hasSize(ModeratorSignInFailures.DAILY_LIMIT + 2);
    mockMvc
        .perform(get("/api/admin/auth-audits").cookie(session))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[?(@.action == 'LOGIN_FAILED')].times").value(100))
        .andExpect(jsonPath("$[*].action").value(hasItems("MFA_ENROLLED", "MFA_FAILED")));
  }

  private List<String> failed() {
    return jdbc.queryForList(
        "SELECT action FROM identity_auth_audit WHERE action LIKE '%FAILED' ORDER BY action",
        String.class);
  }

  private ResultActions login(String email, String password) throws Exception {
    return mockMvc.perform(
        post("/api/v1/auth/sessions")
            .with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}"));
  }

  private ResultActions send(String path, String body, Cookie session) throws Exception {
    return mockMvc.perform(
        post(path)
            .cookie(session)
            .with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content(body));
  }
}
