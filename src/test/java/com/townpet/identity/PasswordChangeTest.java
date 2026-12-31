package com.townpet.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.townpet.support.PostgresSpringTest;
import jakarta.servlet.http.Cookie;
import java.time.Instant;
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

  @Test
  void aModeratorNeedsThePasswordAndANewCode() throws Exception {
    String longer = "a much longer password";
    member("operator", true);
    jdbc.update(
        "UPDATE identity_credential SET role = 'MODERATOR' WHERE email = 'operator@example.com'");
    Cookie here = signedIn("operator");
    Cookie elsewhere = signedIn("operator");
    changeModerator(here, OLD, longer, "000000").andExpect(status().isForbidden());

    String secret =
        JsonPath.read(
            mockMvc
                .perform(post("/api/v1/auth/mfa/enrollment").cookie(here).with(csrf()))
                .andReturn()
                .getResponse()
                .getContentAsString(),
            "$.secret");
    long step = Instant.now().getEpochSecond() / 30;
    String used = new TotpService().generate(secret, step);
    String fresh = new TotpService().generate(secret, step + 1);
    mockMvc
        .perform(
            post("/api/v1/auth/mfa/enrollment/confirm")
                .cookie(here)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"code\":\"" + used + "\"}"))
        .andExpect(status().isOk());

    changeModerator(here, "Wrong-password-1", longer, fresh)
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("PASSWORD_MISMATCH"));
    changeModerator(here, OLD, NEW, fresh)
        .andExpect(jsonPath("$.code").value("PASSWORD_NOT_ALLOWED"));
    changeModerator(here, OLD, longer, used)
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("MFA_CODE_INVALID"));
    login("operator", OLD).andExpect(status().isCreated());

    changeModerator(here, OLD, longer, fresh).andExpect(status().isNoContent());

    mockMvc.perform(get("/api/admin/auth-audits").cookie(here)).andExpect(status().isOk());
    mockMvc
        .perform(get("/api/v1/members/me").cookie(elsewhere))
        .andExpect(status().isUnauthorized());
    login("operator", OLD).andExpect(status().isUnauthorized());
    login("operator", longer).andExpect(status().isCreated());
  }

  private ResultActions changeModerator(Cookie session, String current, String next, String code)
      throws Exception {
    return mockMvc.perform(
        put("/api/admin/password")
            .cookie(session)
            .with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content(
                "{\"currentPassword\":\"%s\",\"newPassword\":\"%s\",\"code\":\"%s\"}"
                    .formatted(current, next, code)));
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
