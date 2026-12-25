package com.townpet.trustsafety;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.townpet.identity.MfaTestSupport;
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
import org.springframework.test.web.servlet.ResultActions;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@Tag("integration")
class TrustReportReviewTest {

  @DynamicPropertySource
  static void databaseProperties(DynamicPropertyRegistry registry) {
    PostgresTestContainer.register(registry);
  }

  @Autowired MockMvc mockMvc;
  @Autowired JdbcTemplate jdbc;

  @Test
  void aReviewNeedsAKnownStatusAndRecordsTheReviewer() throws Exception {
    UUID report = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO trust_report (id, reporter_member_id, target_type, target_id, reason, status,"
            + " created_at) SELECT ?, member_id, 'PUBLICATION', ?, 'SPAM', 'OPEN', CURRENT_TIMESTAMP"
            + " FROM identity_credential WHERE email = 'demo-member-1@townpet.local'",
        report,
        UUID.randomUUID());
    jdbc.update(
        "UPDATE identity_credential SET password_hash = (SELECT password_hash FROM"
            + " identity_credential WHERE email = ?) WHERE email = ?",
        "demo-member-1@townpet.local",
        "demo-moderator@townpet.local");
    Cookie moderator =
        MfaTestSupport.completeEnrollment(mockMvc, login("demo-moderator@townpet.local"));

    review(report, moderator, "{\"status\":\"ANYTHING\"}").andExpect(status().isBadRequest());
    review(report, moderator, "{\"status\":\"REVIEWED\"}").andExpect(status().isOk());

    assertThat(
            jdbc.queryForObject(
                "SELECT c.email FROM trust_report r JOIN identity_credential c"
                    + " ON c.member_id = r.reviewed_by"
                    + " WHERE r.id = ? AND r.status = 'REVIEWED' AND r.reviewed_at IS NOT NULL",
                String.class,
                report))
        .isEqualTo("demo-moderator@townpet.local");
  }

  private ResultActions review(UUID report, Cookie moderator, String body) throws Exception {
    return mockMvc.perform(
        patch("/api/admin/reports/{id}", report)
            .cookie(moderator)
            .with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content(body));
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
