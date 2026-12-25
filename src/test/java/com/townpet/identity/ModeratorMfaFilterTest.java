package com.townpet.identity;

import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.townpet.support.PostgresSpringTest;
import java.net.URI;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

@PostgresSpringTest
class ModeratorMfaFilterTest {
  @Autowired MockMvc mockMvc;

  @ParameterizedTest
  @ValueSource(
      strings = {
        "/api/v1/trust-reports",
        "/api/reports",
        "/actuator/metrics",
        "/api/v1/operations/web-vitals/summary",
        "/api/ops/web-vitals/summary",
        "/api/admin/reports",
        // Spring routes on the decoded path, so an encoded letter must not skip the filter.
        "/api/%61dmin/reports"
      })
  // Proven: caught moderator routes that skipped the second factor (71fe186).
  void moderatorWithoutMfaIsRejected(String path) throws Exception {
    mockMvc
        .perform(get(URI.create(path)).with(user("moderator").roles("MODERATOR")))
        .andExpect(status().isForbidden());
  }

  @Test
  void webVitalsStayOpenBeforeMfa() throws Exception {
    mockMvc
        .perform(
            post("/api/v1/operations/web-vitals")
                .with(user("moderator").roles("MODERATOR"))
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}"))
        .andExpect(status().is(not(403)));
  }
}
