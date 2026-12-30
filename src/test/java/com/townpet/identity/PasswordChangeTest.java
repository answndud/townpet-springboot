package com.townpet.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.townpet.support.PostgresSpringTest;
import jakarta.servlet.http.Cookie;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@PostgresSpringTest
class PasswordChangeTest {
  private static final String OLD = "Harbor-lamp-27";
  private static final String NEW = "Quiet-river-58";

  @Autowired MockMvc mockMvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired PasswordEncoder passwords;

  @Test
  void aNewPasswordNeedsTheOldOneAndSignsOutOtherDevices() throws Exception {
    member("changer", false);
    Cookie here = signedIn("changer");
    Cookie elsewhere = signedIn("changer");

    change(here, "Wrong-password-1", NEW)
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("PASSWORD_MISMATCH"));
    change(here, OLD, "tooweakpassword").andExpect(status().isBadRequest());
    mockMvc.perform(get("/api/v1/members/me").cookie(elsewhere)).andExpect(status().isOk());

    change(here, OLD, NEW).andExpect(status().isNoContent());

    mockMvc.perform(get("/api/v1/members/me").cookie(here)).andExpect(status().isOk());
    mockMvc
        .perform(get("/api/v1/members/me").cookie(elsewhere))
        .andExpect(status().isUnauthorized());
    login("changer", OLD).andExpect(status().isUnauthorized());
    login("changer", NEW).andExpect(status().isCreated());
  }

  @Test
  void aSharedExampleAccountKeepsItsPassword() throws Exception {
    member("shared", true);

    change(signedIn("shared"), OLD, NEW)
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("ACCOUNT_PROTECTED"));
    login("shared", OLD).andExpect(status().isCreated());
  }

  private void member(String name, boolean locked) {
    UUID id = UUID.randomUUID();
    String email = name + "@example.com";
    jdbc.update(
        "INSERT INTO member_account (id, email, nickname) VALUES (?, ?, ?)", id, email, name);
    jdbc.update(
        "INSERT INTO identity_credential (id, member_id, email, password_hash, enabled, role,"
            + " lifecycle_locked, email_verified_at) VALUES (?, ?, ?, ?, true, 'MEMBER', ?, now())",
        UUID.randomUUID(),
        id,
        email,
        passwords.encode(OLD),
        locked);
  }

  private Cookie signedIn(String name) throws Exception {
    Cookie session =
        login(name, OLD)
            .andExpect(status().isCreated())
            .andReturn()
            .getResponse()
            .getCookie("SESSION");
    assertThat(session).isNotNull();
    return session;
  }

  private ResultActions login(String name, String password) throws Exception {
    return mockMvc.perform(
        post("/api/v1/auth/sessions")
            .with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content(
                "{\"email\":\"%s@example.com\",\"password\":\"%s\"}".formatted(name, password)));
  }

  private ResultActions change(Cookie session, String current, String next) throws Exception {
    return mockMvc.perform(
        put("/api/v1/auth/password")
            .cookie(session)
            .with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content(
                "{\"currentPassword\":\"%s\",\"newPassword\":\"%s\"}"
                    .formatted(current, next)));
  }
}
