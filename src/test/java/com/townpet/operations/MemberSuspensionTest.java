package com.townpet.operations;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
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
    search("", true).andExpect(jsonPath("$.items[0].id").value(member.toString()));

    jdbc.update(
        "UPDATE identity_credential SET suspended_until = now() - interval '1 second'"
            + " WHERE member_id = ?",
        member);
    login(EMAIL, PASSWORD).andExpect(status().isCreated());
    search("", true).andExpect(jsonPath("$.items").isEmpty());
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
    UUID commentHiddenBefore = comment(gathering, "먼저 숨긴 댓글");
    UUID comment = comment(gathering, "보이는 댓글");
    asModerator(
            post("/api/admin/comments/{id}/moderation", commentHiddenBefore),
            "{\"action\":\"DELETE\",\"reason\":\"광고\"}")
        .andExpect(status().isOk());

    act("hide-content", "").andExpect(status().isOk());
    assertThat(visible()).doesNotContain(hiddenBefore, gathering);
    assertThat(visibleComments()).isEmpty();
    act("restore-content", "").andExpect(status().isOk());
    assertThat(visible()).contains(gathering).doesNotContain(hiddenBefore);
    assertThat(visibleComments()).contains(comment).doesNotContain(commentHiddenBefore);
    awaitNotification(member, "숨겼던 글과 댓글이 다시 공개되었습니다");

    asModerator(
            patch("/api/admin/moderation/content/GATHERING/{id}/visibility", hiddenBefore),
            "{\"visible\":true,\"reason\":\"재검토\"}")
        .andExpect(status().isOk());
    awaitNotification(member, "숨겼던 글이 다시 공개되었습니다");
    asModerator(
            post("/api/admin/comments/{id}/moderation", commentHiddenBefore),
            "{\"action\":\"RESTORE\",\"reason\":\"재검토\"}")
        .andExpect(status().isOk());
    awaitNotification(member, "숨겼던 댓글이 다시 공개되었습니다");

    act("warn", "").andExpect(status().isOk());
    awaitNotification(member, "운영자가 경고했습니다");
    asModerator(get("/api/admin/members/{id}", member), "")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.member.email").value(EMAIL))
        .andExpect(jsonPath("$.posts[?(@.id == '" + hiddenBefore + "')].hidden").value(false))
        .andExpect(jsonPath("$.actions[0].action").value("WARN"));
    search("DEMO-member-1@", false).andExpect(jsonPath("$.items[0].id").value(member.toString()));
    search("%", false).andExpect(jsonPath("$.items").isEmpty());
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
    assertThat(
            jdbc.queryForList(
                "SELECT DISTINCT target_path FROM notification WHERE type = 'MODERATION'",
                String.class))
        .containsExactly("/rules");
  }

  @Test
  void theNewestPostsAndCommentsShowUntilTakenDownAndTheLogNamesThem() throws Exception {
    UUID gathering = gathering("광고 모임");
    String shown = "$.items[?(@.id == '" + gathering + "')]";
    asModerator(get("/api/admin/recent?show=POSTS"), "")
        .andExpect(status().isOk())
        .andExpect(jsonPath(shown + ".kind").value("GATHERING"))
        .andExpect(jsonPath(shown + ".authorNickname").isNotEmpty());
    asModerator(get("/api/admin/recent?show=COMMENTS"), "")
        .andExpect(jsonPath(shown).isEmpty());
    asModerator(
            patch("/api/admin/moderation/content/GATHERING/{id}/visibility", gathering),
            "{\"visible\":false,\"reason\":\"광고\"}")
        .andExpect(status().isOk());
    asModerator(get("/api/admin/recent"), "").andExpect(jsonPath(shown).isEmpty());

    String first =
        asModerator(get("/api/admin/moderation-logs?limit=1"), "")
            .andExpect(jsonPath("$.items[0].targetTitle").value("광고 모임"))
            .andExpect(jsonPath("$.items[0].actorNickname").isNotEmpty())
            .andReturn()
            .getResponse()
            .getContentAsString();
    act("warn", "").andExpect(status().isOk());
    act("warn", "").andExpect(status().isOk());
    String second =
        asModerator(get("/api/admin/moderation-logs?limit=1"), "")
            .andReturn()
            .getResponse()
            .getContentAsString();
    asModerator(
            get("/api/admin/moderation-logs?limit=1&cursor=" + JsonPath.read(second, "$.nextCursor")),
            "")
        .andExpect(jsonPath("$.items[0].action").value("WARN"));
    assertThat(first).isNotEqualTo(second);
  }

  @Test
  void anOperatorResetsANicknameAndBannedWordsApplyToNamesAndIntroductions() throws Exception {
    String before =
        jdbc.queryForObject(
            "SELECT nickname FROM member_account WHERE id = ?", String.class, member);
    jdbc.update("INSERT INTO banned_word (word) VALUES ('나쁜말')");
    try {
      act("reset-nickname", "").andExpect(status().isOk());
      awaitNotification(member, "운영자가 닉네임을 바꿨습니다");
      Cookie session = login(EMAIL, PASSWORD).andReturn().getResponse().getCookie("SESSION");
      asMember(session, put("/api/v1/members/me/nickname"), "{\"nickname\":\"나쁜_말\"}")
          .andExpect(jsonPath("$.code").value("NICKNAME_NOT_ALLOWED"));
      asMember(session, put("/api/v1/members/me/profile"), "{\"bio\":\"나쁜 말\"}")
          .andExpect(jsonPath("$.code").value("BANNED_WORD"));
      asMember(session, put("/api/v1/members/me/profile"), "{\"bio\":\"안녕하세요\"}")
          .andExpect(status().isOk());
      act("reset-bio", "").andExpect(status().isOk());
      asMember(session, get("/api/v1/members/me"), "")
          .andExpect(jsonPath("$.bio").isEmpty())
          .andExpect(jsonPath("$.nickname").value(org.hamcrest.Matchers.startsWith("회원_")));
    } finally {
      jdbc.update("DELETE FROM banned_word WHERE word = '나쁜말'");
      jdbc.update("UPDATE member_account SET nickname = ? WHERE id = ?", before, member);
    }
  }

  @Test
  void whatAWithdrawnMemberLeftCanStillBeTakenDown() throws Exception {
    UUID left = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO member_account (id, email, nickname, deleted_at) VALUES (?, ?, '탈퇴한 회원', now())",
        left,
        "deleted-" + left + "@deleted.invalid");
    UUID gathering = gathering("남은 모임");
    jdbc.update("UPDATE gathering SET host_member_id = ? WHERE id = ?", left, gathering);

    asModerator(get("/api/admin/members/{id}", left), "")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.member.email").isEmpty())
        .andExpect(jsonPath("$.member.deletedAt").isNotEmpty())
        .andExpect(jsonPath("$.posts[0].id").value(gathering.toString()));
    asModerator(
            post("/api/admin/moderation/users/hide-content"),
            "{\"memberId\":\"" + left + "\",\"reason\":\"광고\"}")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.affectedPublications").value(1));
    asModerator(
            post("/api/admin/moderation/users/hide-content"),
            "{\"memberId\":\"" + UUID.randomUUID() + "\",\"reason\":\"광고\"}")
        .andExpect(status().isNotFound());
  }

  private UUID comment(UUID target, String body) {
    UUID id = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO engagement_comment (id, content_kind, content_id, author_member_id, body,"
            + " lifecycle, created_at, updated_at)"
            + " VALUES (?, 'GATHERING', ?, ?, ?, 'ACTIVE', now(), now())",
        id,
        target,
        member,
        body);
    return id;
  }

  private List<UUID> visibleComments() {
    return jdbc.queryForList(
        "SELECT id FROM engagement_comment WHERE author_member_id = ? AND lifecycle = 'ACTIVE'",
        UUID.class,
        member);
  }

  private ResultActions asMember(Cookie session, MockHttpServletRequestBuilder request, String body)
      throws Exception {
    return mockMvc.perform(
        request
            .cookie(session)
            .with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content(body));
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
