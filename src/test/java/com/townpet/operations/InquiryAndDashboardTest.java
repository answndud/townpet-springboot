package com.townpet.operations;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.townpet.support.PostgresSpringTest;
import com.townpet.support.SentNotifications;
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
  @Autowired CorrectionRequestController inquiries;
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

    operations.handle(moderator, id, new AdminOperationsController.HandleRequest("REVIEWED", " 고쳤습니다 "));

    assertThat(dashboard.dashboard().openInquiries()).isEqualTo(waiting);
    org.assertj.core.api.Assertions.assertThatThrownBy(
            () ->
                operations.handle(
                    moderator, id, new AdminOperationsController.HandleRequest("REJECTED", null)))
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
    signInAs("MEMBER");
    assertThat(inquiries.mine(member).getFirst().answer()).isEqualTo("고쳤습니다");
    assertThat(inquiries.mine(moderator)).isEmpty();
  }

  @Test
  void addressesOfGuestsAreForgottenAfterNinetyDays() {
    jdbc.update(
        "INSERT INTO correction_request (id, kind, title, body, reply_email, created_at) VALUES"
            + " (gen_random_uuid(), 'INQUIRY', '오래된 문의', '내용', 'a@example.com', now() - interval '91 days'),"
            + " (gen_random_uuid(), 'INQUIRY', '새 문의', '내용', 'b@example.com', now() - interval '89 days')");

    new GuestReplyAddressCleanup(jdbc, java.time.Clock.systemUTC()).deleteExpired();

    assertThat(
            jdbc.queryForList(
                "SELECT reply_email FROM correction_request WHERE reply_email IS NOT NULL"
                    + " AND title LIKE '%문의'",
                String.class))
        .containsExactly("b@example.com");
    // The other tests count the waiting inquiries and the mails about them.
    jdbc.update("DELETE FROM correction_request WHERE title IN ('오래된 문의', '새 문의')");
  }

  @Test
  void mailsOfTheLastDayAreCounted() {
    jdbc.update(
        "INSERT INTO mail_delivery VALUES (gen_random_uuid(), true, now()),"
            + " (gen_random_uuid(), true, now() - interval '2 days'),"
            + " (gen_random_uuid(), false, now())");

    assertThat(dashboard.dashboard().mailsLastDay()).isOne();
    assertThat(dashboard.dashboard().failedMailsLastDay()).isOne();
  }

  @Test
  void theDashboardShowsTheDiskTheLastBackupAndNotificationsThatAreLate() {
    AdminDashboardController.Server before = dashboard.dashboard().server();
    assertThat(before.freeBytes()).isPositive().isLessThan(before.totalBytes());
    assertThat(before.lastBackupAt()).isNull();

    java.time.Instant finished = java.time.Instant.parse("2026-12-30T20:30:00Z");
    jdbc.update(
        "INSERT INTO last_backup (finished_at) VALUES (?)", java.sql.Timestamp.from(finished));
    for (String[] event : new String[][] {{"11", null}, {"9", null}, {"11", "11"}}) {
      jdbc.update(
          "INSERT INTO event_publication (id, event_type, listener_id, serialized_event,"
              + " completion_attempts, publication_date, completion_date) VALUES"
              + " (gen_random_uuid(), 't', 'l', '{}', 3, now() - ?::int * interval '1 minute',"
              + " now() - ?::int * interval '1 minute')",
          event[0],
          event[1]);
    }

    AdminDashboardController.Server after = dashboard.dashboard().server();
    assertThat(after.lastBackupAt()).isEqualTo(finished);
    assertThat(after.lateNotifications()).isEqualTo(before.lateNotifications() + 1);
    jdbc.update("DELETE FROM event_publication WHERE listener_id = 'l'");
  }

  @Test
  void aBrokenPageIsCountedWithoutItsQuery() throws Exception {
    String broken =
        "{\"name\":\"TypeError\",\"route\":\"/market/1\",\"place\":\"index-a1.js:1:204\"}";
    send("/api/v1/client-errors", broken);
    send("/api/v1/client-errors", broken);
    for (String refused :
        new String[] {
          "{\"name\":\"TypeError\",\"route\":\"/reset-password?token=secret\"}",
          "{\"name\":\"내가 쓴 글\",\"route\":\"/\"}",
          "{\"name\":\"TypeError\",\"route\":\"/\",\"place\":\"내가 쓴 글\"}"
        })
      mockMvc
          .perform(
              post("/api/v1/client-errors")
                  .with(csrf())
                  .contentType(MediaType.APPLICATION_JSON)
                  .content(refused))
          .andExpect(status().is4xxClientError());

    assertThat(
            jdbc.queryForList(
                "SELECT name || ' ' || route || ' ' || place FROM client_error", String.class))
        .containsExactly(
            "TypeError /market/1 index-a1.js:1:204", "TypeError /market/1 index-a1.js:1:204");
    mockMvc
        .perform(
            org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(
                "/api/admin/client-errors")
                .with(
                    org.springframework.security.test.web.servlet.request
                        .SecurityMockMvcRequestPostProcessors.user("someone")
                        .roles("MEMBER")))
        .andExpect(status().isForbidden());
  }

  private static void signInAs(String role) {
    SecurityContextHolder.getContext()
        .setAuthentication(
            new org.springframework.security.authentication.TestingAuthenticationToken(
                "someone", "", "ROLE_" + role));
  }

  @Test
  void everyOperatorHearsOfANewInquiryAndAGuestCannotBeAnswered() throws Exception {
    mockMvc
        .perform(
            post("/api/corrections")
                .with(csrf())
                .with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.anonymous())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"kind\":\"INQUIRY\",\"title\":\"비회원 문의\",\"body\":\"내용\"}"))
        .andExpect(status().isCreated());
    assertThat(SentNotifications.of(jdbc, "/admin/corrections"))
        .containsExactly("demo-moderator@townpet.local INQUIRY");

    signInAs("MODERATOR");
    UUID id =
        jdbc.queryForObject(
            "SELECT id FROM correction_request WHERE title = '비회원 문의'", UUID.class);
    org.assertj.core.api.Assertions.assertThatThrownBy(
            () ->
                operations.handle(
                    account("MODERATOR"),
                    id,
                    new AdminOperationsController.HandleRequest("REVIEWED", "답변")))
        .hasMessageContaining("400");
    operations.handle(
        account("MODERATOR"), id, new AdminOperationsController.HandleRequest("REVIEWED", null));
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
