package com.townpet.identity;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.townpet.support.PostgresTestContainer;
import jakarta.servlet.http.Cookie;
import java.util.Objects;
import java.util.UUID;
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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** {@code moderation_action.reason} holds 500 characters, so every moderation input stops there. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@Tag("integration")
class ModerationReasonLengthTest {
  private static final String LONGEST = "가".repeat(500);
  private static final String TOO_LONG = LONGEST + "가";

  @DynamicPropertySource
  static void databaseProperties(DynamicPropertyRegistry registry) {
    PostgresTestContainer.register(registry);
  }

  @Autowired MockMvc mockMvc;
  @Autowired JdbcTemplate jdbc;

  @Test
  void moderationActionsAcceptFiveHundredCharactersAndRejectMore() throws Exception {
    Cookie member = login("demo-member-1@townpet.local");
    String publicationId =
        new ObjectMapper()
            .readTree(
                mockMvc
                    .perform(
                        post("/api/v1/publications")
                            .cookie(member)
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"title\":\"제목\",\"body\":\"본문\"}"))
                    .andExpect(status().isCreated())
                    .andReturn()
                    .getResponse()
                    .getContentAsString())
            .path("id")
            .asText();
    UUID memberId =
        jdbc.queryForObject(
            "SELECT member_id FROM identity_credential WHERE email = ?",
            UUID.class,
            "demo-member-2@townpet.local");
    // The seeded moderator has its own password; reuse the member's so the shared helper works.
    jdbc.update(
        "UPDATE identity_credential SET password_hash = (SELECT password_hash FROM"
            + " identity_credential WHERE email = ?) WHERE email = ?",
        "demo-member-1@townpet.local",
        "demo-moderator@townpet.local");
    Cookie moderator =
        MfaTestSupport.completeEnrollment(mockMvc, login("demo-moderator@townpet.local"));

    for (String path :
        new String[] {
          "/api/admin/moderation/users/hide-content",
          "/api/admin/moderation/users/restore-content",
          "/api/admin/moderation/users/sanction"
        }) {
      String body = "{\"memberId\":\"" + memberId + "\",\"reason\":\"%s\"}";
      expectLimit(post(path), moderator, body, 200);
    }
    expectLimit(
        patch("/api/admin/moderation/posts/{id}/visibility", publicationId),
        moderator,
        "{\"visible\":false,\"reason\":\"%s\"}",
        200);
    expectLimit(
        post("/api/admin/moderation/direct"),
        moderator,
        "{\"targetType\":\"PUBLICATION\",\"targetId\":\""
            + publicationId
            + "\",\"action\":\"WARN\",\"reason\":\"%s\"}",
        200);
  }

  private void expectLimit(
      MockHttpServletRequestBuilder request, Cookie moderator, String body, int accepted)
      throws Exception {
    request.cookie(moderator).with(csrf()).contentType(MediaType.APPLICATION_JSON);
    mockMvc
        .perform(request.content(body.formatted(TOO_LONG)))
        .andExpect(status().isBadRequest());
    mockMvc.perform(request.content(body.formatted(LONGEST))).andExpect(status().is(accepted));
  }

  private Cookie login(String email) throws Exception {
    return Objects.requireNonNull(
        mockMvc
            .perform(
                post("/api/v1/auth/sessions")
                    .with(csrf())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"email\":\"" + email + "\",\"password\":\"townpet-demo-123!\"}"))
            .andExpect(status().isCreated())
            .andReturn()
            .getResponse()
            .getCookie("SESSION"));
  }
}
