package com.townpet.operations;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.townpet.identity.MfaTestSupport;
import com.townpet.support.PostgresSpringTest;
import jakarta.servlet.http.Cookie;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@PostgresSpringTest
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class MemberSuspensionTest {
  private static final String EMAIL = "demo-member-1@townpet.local";
  private static final String PASSWORD = "townpet-demo-123!";

  @Autowired MockMvc mockMvc;
  @Autowired JdbcTemplate jdbc;
  private Cookie moderator;
  private UUID member;

  @BeforeEach
  void signIn() throws Exception {
    if (moderator == null) {
      moderator =
          MfaTestSupport.completeEnrollment(
              mockMvc,
              login("demo-moderator@townpet.local", PASSWORD)
                  .andReturn()
                  .getResponse()
                  .getCookie("SESSION"));
    }
    member =
        jdbc.queryForObject(
            "SELECT member_id FROM identity_credential WHERE email = ?", UUID.class, EMAIL);
  }

  @Test
  void aSuspendedMemberReadsWhyAndMaySignInAfterTheEnd() throws Exception {
    act("sanction", ",\"days\":7").andExpect(status().isOk());
    login(EMAIL, PASSWORD)
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("ACCOUNT_SUSPENDED"))
        .andExpect(jsonPath("$.suspensionReason").value("도배"))
        .andExpect(jsonPath("$.suspendedUntil").isNotEmpty());
    login(EMAIL, "wrong-password-1!")
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value(org.hamcrest.Matchers.not("ACCOUNT_SUSPENDED")))
        .andExpect(jsonPath("$.suspensionReason").doesNotExist());
    search("", true).andExpect(jsonPath("$[0].id").value(member.toString()));

    jdbc.update(
        "UPDATE identity_credential SET suspended_until = now() - interval '1 second'"
            + " WHERE member_id = ?",
        member);
    login(EMAIL, PASSWORD).andExpect(status().isCreated());
    search("", true).andExpect(jsonPath("$").isEmpty());
    act("lift-sanction", "").andExpect(status().isConflict());

    act("sanction", "").andExpect(status().isOk());
    login(EMAIL, PASSWORD)
        .andExpect(jsonPath("$.code").value("ACCOUNT_SUSPENDED"))
        .andExpect(jsonPath("$.suspendedUntil").doesNotExist());
    act("lift-sanction", "").andExpect(status().isOk());
    login(EMAIL, PASSWORD).andExpect(status().isCreated());
  }

  @Test
  void hidingAndRestoringCoversEveryKindButKeepsPostsHiddenOneByOne() throws Exception {
    UUID hiddenBefore = gathering("먼저 숨긴 모임");
    UUID gathering = gathering("보이는 모임");
    asModerator(
            patch("/api/admin/moderation/content/GATHERING/{id}/visibility", hiddenBefore),
            "{\"visible\":false,\"reason\":\"광고\"}")
        .andExpect(status().isOk());
    awaitNotification(member, "쓴 글이 숨겨졌습니다");

    act("hide-content", "").andExpect(status().isOk());
    assertThat(visible()).doesNotContain(hiddenBefore, gathering);
    act("restore-content", "").andExpect(status().isOk());
    assertThat(visible()).contains(gathering).doesNotContain(hiddenBefore);

    act("warn", "").andExpect(status().isOk());
    awaitNotification(member, "운영자가 경고했습니다");
    asModerator(get("/api/admin/members/{id}", member), "")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.member.email").value(EMAIL))
        .andExpect(jsonPath("$.posts[?(@.id == '" + hiddenBefore + "')].hidden").value(true))
        .andExpect(jsonPath("$.actions[0].action").value("WARN"));
    search("DEMO-member-1@", false).andExpect(jsonPath("$[0].id").value(member.toString()));
    search("%", false).andExpect(jsonPath("$").isEmpty());
  }

  @Test
  void aReporterHearsOnceThatTheReportWasSettled() throws Exception {
    UUID report = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO trust_report (id, reporter_member_id, target_type, target_id, reason)"
            + " VALUES (?, ?, 'PUBLICATION', ?, 'SPAM')",
        report,
        member,
        UUID.randomUUID());
    for (String status : List.of("REVIEWED", "REJECTED")) {
      asModerator(patch("/api/admin/reports/{id}", report), "{\"status\":\"" + status + "\"}")
          .andExpect(status().isOk());
    }
    awaitNotification(member, "신고하신 내용을 확인했습니다");
    assertThat(notifications(member, "신고하신 내용을 확인했습니다")).isEqualTo(1);
  }

  private ResultActions act(String action, String more) throws Exception {
    return asModerator(
        post("/api/admin/moderation/users/" + action),
        "{\"memberId\":\"" + member + "\",\"reason\":\"도배\"" + more + "}");
  }

  private ResultActions search(String query, boolean suspended) throws Exception {
    return asModerator(
            post("/api/admin/members/search"),
            "{\"query\":\"" + query + "\",\"suspendedOnly\":" + suspended + "}")
        .andExpect(status().isOk());
  }

  private ResultActions asModerator(MockHttpServletRequestBuilder request, String body)
      throws Exception {
    return mockMvc.perform(
        request
            .cookie(moderator)
            .with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content(body));
  }

  private ResultActions login(String email, String password) throws Exception {
    return mockMvc.perform(
        post("/api/v1/auth/sessions")
            .with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}"));
  }

  private UUID gathering(String title) {
    UUID id = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO gathering (id, host_member_id, title, description, location, starts_at,"
            + " capacity) VALUES (?, ?, ?, '내용', '장소', now() + interval '1 day', 5)",
        id,
        member,
        title);
    return id;
  }

  private List<UUID> visible() {
    return jdbc.queryForList(
        "SELECT id FROM gathering WHERE host_member_id = ? AND hidden_at IS NULL",
        UUID.class,
        member);
  }

  private int notifications(UUID recipient, String title) {
    Integer count =
        jdbc.queryForObject(
            "SELECT count(*) FROM notification WHERE recipient_member_id = ? AND title = ?",
            Integer.class,
            recipient,
            title);
    return count == null ? 0 : count;
  }

  /** Notifications are written after the commit, by another thread. */
  private void awaitNotification(UUID recipient, String title) throws InterruptedException {
    for (int tries = 0; tries < 50 && notifications(recipient, title) == 0; tries++) {
      Thread.sleep(100);
    }
    assertThat(notifications(recipient, title)).isPositive();
  }
}
