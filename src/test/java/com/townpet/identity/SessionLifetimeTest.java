package com.townpet.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.townpet.support.PostgresSpringTest;
import jakarta.servlet.http.Cookie;
import java.time.Duration;
import java.util.Objects;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/** Members stay signed in for 14 days after a visit, moderators for 30 minutes. */
@PostgresSpringTest
class SessionLifetimeTest {
  @Autowired private MockMvc mockMvc;
  @Autowired private JdbcTemplate jdbc;

  @Test
  void aMemberStaysSignedInForFourteenDaysAfterEachVisit() throws Exception {
    Cookie session = login("demo-member-1@townpet.local");
    assertThat(session.getMaxAge()).isGreaterThan((int) Duration.ofDays(14).toSeconds());

    lastVisit(Duration.ofDays(13));
    mockMvc.perform(get("/api/v1/members/me").cookie(session)).andExpect(status().isOk());
    // The visit counts from now on, so another 13 days are fine.
    lastVisit(Duration.ofDays(13));
    mockMvc.perform(get("/api/v1/members/me").cookie(session)).andExpect(status().isOk());

    lastVisit(Duration.ofDays(15));
    mockMvc.perform(get("/api/v1/members/me").cookie(session)).andExpect(status().isUnauthorized());
  }

  @Test
  void aModeratorIsSignedOutAfterThirtyMinutesOrWithTheBrowser() throws Exception {
    Cookie session = login("demo-moderator@townpet.local");
    assertThat(session.getMaxAge()).isNegative();

    lastVisit(Duration.ofMinutes(29));
    mockMvc.perform(get("/api/v1/members/me").cookie(session)).andExpect(status().isOk());
    lastVisit(Duration.ofMinutes(31));
    mockMvc.perform(get("/api/v1/members/me").cookie(session)).andExpect(status().isUnauthorized());
  }

  private Cookie login(String email) throws Exception {
    return Objects.requireNonNull(
        mockMvc
            .perform(
                post("/api/v1/auth/sessions")
                    .with(csrf())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(
                        "{\"email\":\"" + email + "\",\"password\":\"townpet-demo-123!\"}"))
            .andExpect(status().isCreated())
            .andReturn()
            .getResponse()
            .getCookie("SESSION"));
  }

  private void lastVisit(Duration ago) {
    long time = System.currentTimeMillis() - ago.toMillis();
    jdbc.update(
        "UPDATE spring_session SET last_access_time = ?, expiry_time = ? + max_inactive_interval * 1000",
        time,
        time);
  }
}
