package com.townpet.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.townpet.support.PostgresTestContainer;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@Tag("integration")
class RegistrationTest {
  private static final String PASSWORD = "Harbor-lamp-27";
  private static final String OTHER_PASSWORD = "Meadow-kite-84";

  @Autowired MockMvc mockMvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired LocalAccountTokenCapture accountTokens;

  @DynamicPropertySource
  static void databaseProperties(DynamicPropertyRegistry registry) {
    PostgresTestContainer.register(registry);
  }

  @Test
  void aNewMemberSignsInOnlyAfterVerifyingTheEmail() throws Exception {
    register("new@example.com", PASSWORD, "초코네").andExpect(status().isAccepted());
    login("new@example.com", PASSWORD).andExpect(status().isUnauthorized());

    confirm(token("new@example.com")).andExpect(status().isNoContent());

    login("new@example.com", PASSWORD)
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.role").value("MEMBER"));
  }

  @Test
  void aRegisteredEmailGetsTheSameAnswerAndKeepsItsPassword() throws Exception {
    register("owner@example.com", PASSWORD, "보리네").andExpect(status().isAccepted());
    confirm(token("owner@example.com")).andExpect(status().isNoContent());
    accountTokens.clear();

    register("OWNER@example.com", OTHER_PASSWORD, "다른이름").andExpect(status().isAccepted());

    assertThat(accountTokens.find(AccountTokenPurpose.EMAIL_VERIFICATION, "owner@example.com"))
        .isEmpty();
    login("owner@example.com", OTHER_PASSWORD).andExpect(status().isUnauthorized());
    login("owner@example.com", PASSWORD).andExpect(status().isCreated());
    assertThat(nickname("owner@example.com")).isEqualTo("보리네");
  }

  @Test
  void signingUpAgainBeforeVerifyingReplacesTheFirstAttempt() throws Exception {
    register("twice@example.com", PASSWORD, "먼저온사람").andExpect(status().isAccepted());
    String firstToken = token("twice@example.com");
    register("twice@example.com", OTHER_PASSWORD, "두부네").andExpect(status().isAccepted());

    confirm(firstToken).andExpect(status().isBadRequest());
    confirm(token("twice@example.com")).andExpect(status().isNoContent());

    login("twice@example.com", PASSWORD).andExpect(status().isUnauthorized());
    login("twice@example.com", OTHER_PASSWORD).andExpect(status().isCreated());
    assertThat(nickname("twice@example.com")).isEqualTo("두부네");
  }

  @Test
  void refusesTakenOrReservedNicknamesWeakPasswordsAndMissingConsent() throws Exception {
    register("first@example.com", PASSWORD, "Mango").andExpect(status().isAccepted());

    register("second@example.com", PASSWORD, "mango")
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("NICKNAME_TAKEN"));
    register("second@example.com", PASSWORD, "운영자입니다")
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("NICKNAME_NOT_ALLOWED"));
    register("second@example.com", "alllowercase1", "콩이네").andExpect(status().isBadRequest());
    register("second@example.com", PASSWORD, "콩이네", false).andExpect(status().isBadRequest());

    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM member_account WHERE email = 'second@example.com'",
                Integer.class))
        .isZero();
  }

  private ResultActions register(String email, String password, String nickname) throws Exception {
    return register(email, password, nickname, true);
  }

  private ResultActions register(String email, String password, String nickname, boolean agreed)
      throws Exception {
    return send(
        "/api/v1/auth/registrations",
        "{\"email\":\"%s\",\"password\":\"%s\",\"nickname\":\"%s\",\"agreed\":%s}"
            .formatted(email, password, nickname, agreed));
  }

  private ResultActions login(String email, String password) throws Exception {
    return send(
        "/api/v1/auth/sessions",
        "{\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, password));
  }

  private ResultActions confirm(String token) throws Exception {
    return send(
        "/api/v1/auth/email-verifications/confirmations", "{\"token\":\"%s\"}".formatted(token));
  }

  private ResultActions send(String path, String body) throws Exception {
    return mockMvc.perform(
        post(path).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body));
  }

  private String token(String email) {
    return accountTokens.find(AccountTokenPurpose.EMAIL_VERIFICATION, email).orElseThrow();
  }

  private String nickname(String email) {
    return jdbc.queryForObject(
        "SELECT nickname FROM member_account WHERE email = ?::citext", String.class, email);
  }
}
