package com.townpet.trustsafety;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.townpet.identity.MfaTestSupport;
import com.townpet.support.PostgresSpringTest;
import jakarta.servlet.http.Cookie;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@PostgresSpringTest
class TrustReportReviewTest {

  @Autowired MockMvc mockMvc;
  @Autowired JdbcTemplate jdbc;
  private static @Nullable Cookie moderatorSession;

  @Test
  void aReviewNeedsAKnownStatusAndRecordsTheReviewer() throws Exception {
    UUID report = openReport();
    UUID second = openReport();
    UUID third = openReport();
    Cookie moderator = moderator();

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

    mockMvc
        .perform(
            patch("/api/reports/bulk")
                .cookie(moderator)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"ids\":[\"" + second + "\"],\"status\":\"REJECTED\"}"))
        .andExpect(status().isOk());

    assertThat(statusOf(second)).isEqualTo("REJECTED");
    assertThat(statusOf(third)).isEqualTo("OPEN");
  }

  @Test
  void aReportShowsWhatWasReported() throws Exception {
    Cookie author = login("demo-member-1@townpet.local");
    String post = create("/api/v1/publications", author, "{\"title\":\"글 제목\",\"body\":\"" + "🐶".repeat(201) + "\"}");
    String comment =
        create("/api/v1/publications/" + post + "/comments", author, "{\"body\":\"댓글 내용\"}");
    UUID listing = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO market_listing (id, owner_member_id, kind, title, description, hidden_at)"
            + " VALUES (?, '00000000-0000-4000-8000-000000000201', 'SHARE', '제목', '본문', now())",
        listing);
    UUID postReport = openReport("PUBLICATION", UUID.fromString(post));
    // A guest leaves no name; a member can report the same post only once.
    jdbc.update(
        "INSERT INTO trust_report (id, target_type, target_id, reason, status, created_at)"
            + " VALUES (?, 'PUBLICATION', ?, 'SPAM', 'OPEN', now())",
        UUID.randomUUID(),
        UUID.fromString(post));

    detail(postReport, moderator())
        .andExpect(jsonPath("$.openReports").value(2))
        .andExpect(jsonPath("$.target.title").value("글 제목"))
        .andExpect(jsonPath("$.target.excerpt").value("🐶".repeat(200) + "..."))
        .andExpect(jsonPath("$.target.authorNickname").isNotEmpty())
        .andExpect(jsonPath("$.target.visible").value(true));
    // The oldest comes first, on the first page whatever the other tests leave.
    jdbc.update("UPDATE trust_report SET created_at = '2020-01-01' WHERE id = ?", postReport);
    mockMvc
        .perform(get("/api/admin/reports").cookie(moderator()))
        .andExpect(
            jsonPath("$.items[?(@.id == '" + postReport + "')].target.title").value("글 제목"));
    review(postReport, moderator(), "{\"status\":\"REVIEWED\"}").andExpect(status().isOk());
    detail(postReport, moderator()).andExpect(jsonPath("$.openReports").value(0));
    detail(openReport("COMMENT", UUID.fromString(comment)), moderator())
        .andExpect(jsonPath("$.target.excerpt").value("댓글 내용"))
        .andExpect(jsonPath("$.target.path").value("/posts/" + post + "#comments"))
        .andExpect(jsonPath("$.target.visible").value(true));
    detail(openReport("MARKETPLACE", listing), moderator())
        .andExpect(jsonPath("$.target.title").value("제목"))
        .andExpect(jsonPath("$.target.visible").value(false));
    detail(openReport(), moderator()).andExpect(jsonPath("$.target").isEmpty());

    mockMvc
        .perform(get("/api/admin/reports/{id}", postReport).cookie(author))
        .andExpect(status().isForbidden());
  }

  @Test
  void commentsAreFoundByTheirTextOrAuthor() throws Exception {
    Cookie author = login("demo-member-2@townpet.local");
    String post = create("/api/v1/publications", author, "{\"title\":\"글\",\"body\":\"본문\"}");
    String comment =
        create("/api/v1/publications/" + post + "/comments", author, "{\"body\":\"할인 100% 상담\"}");
    String nickname =
        jdbc.queryForObject(
            "SELECT nickname FROM member_account WHERE id = '00000000-0000-4000-8000-000000000202'",
            String.class);
    for (String text : new String[] {"100% 상", Objects.requireNonNull(nickname)}) {
      mockMvc
          .perform(get("/api/admin/comments").param("q", text).cookie(moderator()))
          .andExpect(jsonPath("$[0].id").value(comment))
          .andExpect(jsonPath("$[0].authorNickname").value(nickname));
    }
    mockMvc
        .perform(get("/api/admin/comments").param("q", "100_ 상").cookie(moderator()))
        .andExpect(jsonPath("$").isEmpty());
  }

  @Test
  void aMemberIsReportedByOthersButNotByThemselves() throws Exception {
    Cookie reporter = login("demo-member-1@townpet.local");
    report(reporter, "00000000-0000-4000-8000-000000000201").andExpect(status().isBadRequest());
    report(reporter, UUID.randomUUID().toString()).andExpect(status().isNotFound());
    String id =
        JsonPath.read(
            report(reporter, "00000000-0000-4000-8000-000000000202")
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString(),
            "$.id");
    report(login("demo-member-3@townpet.local"), "00000000-0000-4000-8000-000000000202")
        .andExpect(status().isCreated());
    assertThat(
            com.townpet.support.SentNotifications.titles(
                jdbc, "demo-moderator@townpet.local", "/admin/reports/" + id))
        .containsExactly("새 신고가 들어왔습니다");
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM notification WHERE type = 'REPORT'", Integer.class))
        .isEqualTo(1);
    detail(UUID.fromString(id), moderator())
        .andExpect(jsonPath("$.target.title").isNotEmpty())
        .andExpect(
            jsonPath("$.target.path").value("/admin/members/00000000-0000-4000-8000-000000000202"));
    mockMvc
        .perform(get("/api/admin/members/00000000-0000-4000-8000-000000000202").cookie(moderator()))
        .andExpect(jsonPath("$.reports[*].id").value(org.hamcrest.Matchers.hasItem(id)));
  }

  private ResultActions report(Cookie reporter, String member) throws Exception {
    return mockMvc.perform(
        post("/api/v1/trust-reports")
            .cookie(reporter)
            .with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"targetType\":\"MEMBER\",\"targetId\":\"" + member + "\",\"reason\":\"ABUSE\"}"));
  }

  private ResultActions detail(UUID report, Cookie moderator) throws Exception {
    return mockMvc
        .perform(get("/api/admin/reports/{id}", report).cookie(moderator))
        .andExpect(status().isOk());
  }

  private String create(String path, Cookie session, String body) throws Exception {
    return JsonPath.read(
        mockMvc
            .perform(
                post(path)
                    .cookie(session)
                    .with(csrf())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(body))
            .andExpect(status().isCreated())
            .andReturn()
            .getResponse()
            .getContentAsString(),
        "$.id");
  }

  /** The second sign-in step can be set up only once in the database of this class. */
  private Cookie moderator() throws Exception {
    if (moderatorSession == null) {
      moderatorSession =
          MfaTestSupport.completeEnrollment(mockMvc, login("demo-moderator@townpet.local"));
    }
    return moderatorSession;
  }

  @Test
  void aListingCanBeReportedUntilItIsHidden() throws Exception {
    UUID listing = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO market_listing (id, owner_member_id, kind, title, description)"
            + " VALUES (?, '00000000-0000-4000-8000-000000000201', 'SHARE', '제목', '본문')",
        listing);

    report("demo-member-2@townpet.local", listing).andExpect(status().isCreated());

    jdbc.update("UPDATE market_listing SET hidden_at = CURRENT_TIMESTAMP WHERE id = ?", listing);
    report("demo-member-1@townpet.local", listing).andExpect(status().isNotFound());
  }

  private ResultActions report(String email, UUID listing) throws Exception {
    return mockMvc.perform(
        post("/api/v1/trust-reports")
            .cookie(login(email))
            .with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content(
                "{\"targetType\":\"MARKETPLACE\",\"targetId\":\"" + listing
                    + "\",\"reason\":\"SPAM\"}"));
  }

  @Test
  void onlyAPostThatCanBeReadIsReported() throws Exception {
    String post =
        create(
            "/api/v1/publications",
            login("demo-member-1@townpet.local"),
            "{\"title\":\"신고할 글\",\"body\":\"본문\"}");
    reportPost(UUID.randomUUID()).andExpect(status().isNotFound());
    reportPost(UUID.fromString(post)).andExpect(status().isCreated());

    jdbc.update(
        "UPDATE publication SET lifecycle = 'HIDDEN' WHERE id = ?", UUID.fromString(post));
    reportPost(UUID.fromString(post)).andExpect(status().isNotFound());
  }

  private ResultActions reportPost(UUID post) throws Exception {
    return mockMvc.perform(
        post("/api/v1/trust-reports")
            .cookie(login("demo-member-2@townpet.local"))
            .with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content(
                "{\"targetType\":\"PUBLICATION\",\"targetId\":\"" + post
                    + "\",\"reason\":\"SPAM\"}"));
  }

  @Test
  void everyReportIsReachedPageByPage() throws Exception {
    // Several share one time, and some were settled before that time was kept.
    jdbc.update(
        "INSERT INTO trust_report (id, target_type, target_id, reason, status, created_at,"
            + " reviewed_at) SELECT gen_random_uuid(), 'PUBLICATION', gen_random_uuid(), 'SPAM',"
            + " status, now() - n / 7 * interval '1 hour',"
            + " CASE WHEN status = 'REVIEWED' AND n > 20 THEN now() - n / 7 * interval '1 minute' END"
            + " FROM generate_series(1, 120) n, (VALUES ('OPEN'), ('REVIEWED')) kinds (status)");
    for (String status : List.of("OPEN", "REVIEWED")) {
      List<String> ids = new ArrayList<>();
      String cursor = "";
      while (cursor != null) {
        String page =
            mockMvc
                .perform(
                    get("/api/admin/reports")
                        .param("status", status)
                        .param("cursor", cursor)
                        .cookie(moderator()))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        List<String> found = JsonPath.read(page, "$.items[*].id");
        assertThat(found).hasSizeLessThanOrEqualTo(100);
        ids.addAll(found);
        cursor = JsonPath.read(page, "$.nextCursor");
      }
      assertThat(ids)
          .containsExactlyInAnyOrderElementsOf(
              jdbc.queryForList(
                  "SELECT id::text FROM trust_report WHERE status = ?", String.class, status));
    }
  }

  private UUID openReport() {
    return openReport("PUBLICATION", UUID.randomUUID());
  }

  private UUID openReport(String type, UUID target) {
    UUID report = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO trust_report (id, reporter_member_id, target_type, target_id, reason, status,"
            + " created_at) SELECT ?, member_id, ?, ?, 'SPAM', 'OPEN', CURRENT_TIMESTAMP"
            + " FROM identity_credential WHERE email = 'demo-member-1@townpet.local'",
        report,
        type,
        target);
    return report;
  }

  private String statusOf(UUID report) {
    return jdbc.queryForObject(
        "SELECT status FROM trust_report WHERE id = ?", String.class, report);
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
