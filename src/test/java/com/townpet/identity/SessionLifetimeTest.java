package com.townpet.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.townpet.support.PostgresSpringTest;
import jakarta.servlet.http.Cookie;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Base64;
import java.util.Objects;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.session.Session;
import org.springframework.session.SessionRepository;
import org.springframework.session.jdbc.JdbcIndexedSessionRepository;
import org.springframework.test.web.servlet.MockMvc;

/** Members stay signed in for 14 days after a visit, moderators for 30 minutes. */
@PostgresSpringTest
class SessionLifetimeTest {
  @Autowired private MockMvc mockMvc;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private JdbcIndexedSessionRepository sessions;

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

  @Test
  void aBusyModeratorSessionEndsTwelveHoursAfterSignIn() throws Exception {
    Cookie session = login("demo-moderator@townpet.local");
    signedIn(sessions, session, Duration.ofMinutes(11 * 60 + 59));
    mockMvc.perform(get("/api/v1/members/me").cookie(session)).andExpect(status().isOk());
    signedIn(sessions, session, Duration.ofHours(12));
    mockMvc.perform(get("/api/v1/members/me").cookie(session)).andExpect(status().isUnauthorized());
    assertThat(sessions.findById(id(session))).isNull();

    Cookie member = login("demo-member-1@townpet.local");
    signedIn(sessions, member, Duration.ofHours(13));
    mockMvc.perform(get("/api/v1/members/me").cookie(member)).andExpect(status().isOk());
  }

  @Test
  void theIncidentToolSignsEverybodyOut() throws Exception {
    Cookie member = login("demo-member-1@townpet.local");
    Cookie moderator = login("demo-moderator@townpet.local");
    String sql =
        Files.readAllLines(Path.of("deploy/incident.sh")).stream()
            .filter(line -> line.startsWith("DELETE "))
            .findFirst()
            .orElseThrow();

    jdbc.update(sql.replace(";", ""));

    mockMvc.perform(get("/api/v1/members/me").cookie(member)).andExpect(status().isUnauthorized());
    mockMvc
        .perform(get("/api/v1/members/me").cookie(moderator))
        .andExpect(status().isUnauthorized());
  }

  private static <S extends Session> void signedIn(
      SessionRepository<S> sessions, Cookie cookie, Duration ago) {
    S session = Objects.requireNonNull(sessions.findById(id(cookie)));
    session.setAttribute(
        ModeratorMfaFilter.SIGNED_IN_AT_ATTRIBUTE, System.currentTimeMillis() - ago.toMillis());
    sessions.save(session);
  }

  private static String id(Cookie cookie) {
    return new String(Base64.getDecoder().decode(cookie.getValue()), StandardCharsets.UTF_8);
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
