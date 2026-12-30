package com.townpet.operations;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.townpet.support.PostgresSpringTest;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.test.context.TestSecurityContextHolder;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

@PostgresSpringTest
@WithMockUser(roles = "MODERATOR")
class InquiryAndDashboardTest {
  @Autowired AdminOperationsController operations;
  @Autowired AdminDashboardController dashboard;
  @Autowired CorrectionRequestRepository requests;
  @Autowired JdbcTemplate jdbc;
  @Autowired MockMvc mockMvc;

  @Test
  void handlingAnInquiryTellsTheMemberOnce() {
    UUID member = account("MEMBER");
    UUID moderator = account("MODERATOR");
    long waiting = dashboard.dashboard().openInquiries();
    UUID id =
        requests
            .save(
                new CorrectionRequestEntity(
                    member, "INQUIRY", "문의", "내용", java.time.Instant.now()))
            .getId();
    assertThat(dashboard.dashboard().openInquiries()).isEqualTo(waiting + 1);

    operations.handle(moderator, id, new AdminOperationsController.HandleRequest("REVIEWED"));

    assertThat(dashboard.dashboard().openInquiries()).isEqualTo(waiting);
    org.assertj.core.api.Assertions.assertThatThrownBy(
            () ->
                operations.handle(
                    moderator, id, new AdminOperationsController.HandleRequest("REJECTED")))
        .hasMessageContaining("409");
    org.awaitility.Awaitility.await()
        .untilAsserted(
            () ->
                assertThat(
                        jdbc.queryForObject(
                            "SELECT count(*) FROM notification WHERE recipient_member_id = ?"
                                + " AND type = 'INQUIRY'",
                            Long.class,
                            member))
                    .isOne());
  }

  @Test
  void theDashboardShowsRepeatedSearchesAndWhereVisitsCameFrom() throws Exception {
    for (String query : new String[] {"산책  코스", "산책 코스", "한번만", "010-1234-5678", "010-1234-5678"})
      send("/api/search/log", "{\"query\":\"" + query + "\",\"route\":\"/\"}");
    for (String host : new String[] {"\"search.naver.com\"", "\"search.naver.com\"", "null"})
      send(
          "/api/acquisition/events",
          "{\"eventName\":\"VISIT\",\"route\":\"/\",\"referrerHost\":" + host + "}");

    // The requests above cleared the signed-in moderator.
    SecurityContextHolder.setContext(TestSecurityContextHolder.getContext());
    AdminDashboardController.Dashboard shown = dashboard.dashboard();

    assertThat(shown.searches())
        .containsExactly(new AdminDashboardController.Usage("산책 코스", 2));
    assertThat(shown.referrers())
        .containsExactly(
            new AdminDashboardController.Usage("search.naver.com", 2),
            new AdminDashboardController.Usage("", 1));
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM search_event WHERE query_text LIKE '%010%'", Long.class))
        .isZero();
  }

  private void send(String path, String body) throws Exception {
    mockMvc
        .perform(post(path).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body))
        .andExpect(status().isNoContent());
  }

  private UUID account(String role) {
    return jdbc.queryForObject(
        "SELECT member_id FROM identity_credential WHERE role = ? ORDER BY email LIMIT 1",
        UUID.class,
        role);
  }
}
