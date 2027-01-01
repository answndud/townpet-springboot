package com.townpet.member;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.townpet.common.DomainProblemException;
import com.townpet.common.GuestSender;
import com.townpet.identity.MfaTestSupport;
import com.townpet.member.api.PostingGuard;
import com.townpet.support.PostgresSpringTest;
import jakarta.servlet.http.Cookie;
import java.util.UUID;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.web.server.ResponseStatusException;

@PostgresSpringTest
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class PostingGuardTest {
  private static final String POST =
      "{\"type\":\"FREE_BOARD\",\"title\":\"제목\",\"body\":\"본문\"}";
  private static final String TWO_LINKS = "https://a.example www.b.example";

  private static final GuestSender GUEST = new GuestSender("sender");

  @Autowired PostingGuard guard;
  @Autowired PostingRules rules;
  @Autowired JdbcTemplate jdbc;
  @Autowired MockMvc mockMvc;
  private Cookie moderator;

  @Test
  void aBannedWordIsFoundThroughSpacesAndSymbols() {
    UUID member = member(30);
    rules.addWord(PostingRules.normalize("Bad Casino"), member);
    try {
      assertRefused("BANNED_WORD", () -> guard.edit(member, "제목", "best b.a-d c a s i n o here"));
      assertThatCode(() -> guard.edit(member, "제목", "a normal text")).doesNotThrowAnyException();
    } finally {
      rules.removeWord("badcasino", member);
    }
  }

  @Test
  void onlyNewMembersAndGuestsAreLimitedToOneLink() {
    UUID newcomer = member(1);
    UUID established = member(30);
    assertRefused("TOO_MANY_LINKS", () -> guard.edit(newcomer, TWO_LINKS));
    assertRefused("TOO_MANY_LINKS", () -> guard.guestPost(GUEST, "제목", TWO_LINKS));
    assertRefused(
        "TOO_MANY_LINKS", () -> guard.edit(newcomer, "https://www.a.example https://b.example"));
    assertThatCode(() -> guard.edit(newcomer, "https://a.example")).doesNotThrowAnyException();
    assertThatCode(() -> guard.edit(newcomer, "https://www.a.example/shop")).doesNotThrowAnyException();
    assertThatCode(() -> guard.edit(established, TWO_LINKS)).doesNotThrowAnyException();
  }

  @Test
  void theEleventhPostWithinAnHourIsRefused() {
    UUID member = member(30);
    for (int index = 0; index < 10; index++) guard.post(member, "글 " + index);
    assertThatThrownBy(() -> guard.post(member, "글")).isInstanceOf(ResponseStatusException.class);
  }

  @Test
  void guestsCannotWriteWhileAModeratorHasSwitchedThemOff() {
    UUID moderator = member(30);
    rules.turn(PostingRules.Switch.GUEST_POSTS, false, moderator);
    rules.turn(PostingRules.Switch.GUEST_COMMENTS, false, moderator);
    try {
      assertRefused("GUEST_WRITING_OFF", () -> guard.guestPost(GUEST, "글"));
      assertRefused("GUEST_WRITING_OFF", () -> guard.guestComment(GUEST, "글"));
    } finally {
      rules.turn(PostingRules.Switch.GUEST_POSTS, true, moderator);
      rules.turn(PostingRules.Switch.GUEST_COMMENTS, true, moderator);
    }
    assertThatCode(() -> guard.guestPost(GUEST, "글")).doesNotThrowAnyException();
    assertThatCode(() -> guard.guestComment(GUEST, "글")).doesNotThrowAnyException();
  }

  @Test
  void membersCannotPublishAnythingWhileAModeratorHasStoppedThem() throws Exception {
    UUID member = member(30);
    UUID reported = publish(member);
    turn("MEMBER_WRITING", false);
    try {
      assertRefused("MEMBER_WRITING_OFF", () -> guard.post(member, "글"));
      assertRefused("MEMBER_WRITING_OFF", () -> guard.comment(member, "글"));
      assertRefused("MEMBER_WRITING_OFF", () -> guard.respond(member));
      assertRefused("MEMBER_WRITING_OFF", () -> guard.edit(member, "글"));
      write(
              member,
              "/api/v1/media/uploads",
              "{\"checksumSha256\":\""
                  + "a".repeat(64)
                  + "\",\"contentType\":\"image/png\",\"byteSize\":10}")
          .andExpect(status().isForbidden())
          .andExpect(jsonPath("$.code").value("MEMBER_WRITING_OFF"));
      write(member, "/api/v1/publications", POST)
          .andExpect(status().isForbidden())
          .andExpect(jsonPath("$.code").value("MEMBER_WRITING_OFF"));
      String settings = "{\"bio\":\"%s\",\"neighborhoodId\":null,\"pets\":[]}";
      mockMvc
          .perform(onboarding(member, settings.formatted("새 소개")))
          .andExpect(status().isForbidden());
      mockMvc.perform(onboarding(member, settings.formatted(""))).andExpect(status().isOk());
      // Reports have to keep coming in, and guests have switches of their own.
      write(
              member,
              "/api/v1/trust-reports",
              "{\"targetType\":\"PUBLICATION\",\"targetId\":\""
                  + reported
                  + "\",\"reason\":\"SPAM\"}")
          .andExpect(status().isCreated());
      assertThatCode(() -> guard.guestPost(GUEST, "글")).doesNotThrowAnyException();
    } finally {
      turn("MEMBER_WRITING", true);
    }
    write(member, "/api/v1/publications", POST).andExpect(status().isCreated());
  }

  @Test
  void onlyARealChangeOfASwitchIsRecorded() throws Exception {
    turn("SIGN_UP", false);
    turn("SIGN_UP", false);
    try {
      mockMvc
          .perform(get("/api/v1/posting-rules"))
          .andExpect(jsonPath("$.signUp").value(false))
          .andExpect(jsonPath("$.memberWriting").value(true));
      mockMvc
          .perform(
              post("/api/v1/auth/registrations")
                  .with(csrf())
                  .contentType(MediaType.APPLICATION_JSON)
                  .content(
                      "{\"email\":\"late@example.com\",\"password\":\"Harbor-lamp-27\",\"nickname\":\"늦은사람\",\"agreed\":true,\"termsVersion\":1,\"privacyVersion\":1}"))
          .andExpect(status().isForbidden())
          .andExpect(jsonPath("$.code").value("SIGN_UP_OFF"));
    } finally {
      turn("SIGN_UP", true);
    }
    assertThat(
            jdbc.queryForList(
                "SELECT m.action FROM moderation_action m JOIN member_account a ON a.id = m.actor_member_id"
                    + " WHERE m.action LIKE 'SIGN_UP%' AND a.email = 'demo-moderator@townpet.local'"
                    + " ORDER BY m.created_at",
                String.class))
        .containsExactly("SIGN_UP_OFF", "SIGN_UP_ON");
    mockMvc
        .perform(get("/api/admin/moderation-logs").cookie(moderator()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items[0].targetType").value("POSTING_SWITCH"));
  }

  @Test
  void aGuestReportsAPostOnce() throws Exception {
    UUID target = publish(member(30));
    String report =
        "{\"targetType\":\"PUBLICATION\",\"targetId\":\"" + target + "\",\"reason\":\"SPAM\"}";
    mockMvc
        .perform(
            post("/api/v1/trust-reports")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(report))
        .andExpect(status().isCreated());
    mockMvc
        .perform(
            post("/api/v1/trust-reports")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(report))
        .andExpect(status().isConflict());
  }

  /** An operator needs the second sign-in step, so a mock role alone gets a 403. */
  private Cookie moderator() throws Exception {
    if (moderator == null) {
      moderator =
          MfaTestSupport.completeEnrollment(
              mockMvc,
              mockMvc
                  .perform(
                      post("/api/v1/auth/sessions")
                          .with(csrf())
                          .contentType(MediaType.APPLICATION_JSON)
                          .content(
                              "{\"email\":\"demo-moderator@townpet.local\",\"password\":\"townpet-demo-123!\"}"))
                  .andReturn()
                  .getResponse()
                  .getCookie("SESSION"));
    }
    return moderator;
  }

  private void turn(String which, boolean on) throws Exception {
    mockMvc
        .perform(
            put("/api/admin/posting-rules/switches/" + which)
                .cookie(moderator())
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"on\":" + on + "}"))
        .andExpect(status().isOk());
  }

  private static MockHttpServletRequestBuilder onboarding(UUID member, String body) {
    return put("/api/v1/members/me/onboarding")
        .with(user(member.toString()).roles("MEMBER"))
        .with(csrf())
        .contentType(MediaType.APPLICATION_JSON)
        .content(body);
  }

  private UUID publish(UUID member) throws Exception {
    String post =
        write(member, "/api/v1/publications", POST)
            .andExpect(status().isCreated())
            .andReturn()
            .getResponse()
            .getContentAsString();
    return UUID.fromString(com.jayway.jsonpath.JsonPath.read(post, "$.id"));
  }

  private ResultActions write(UUID member, String path, String body) throws Exception {
    return mockMvc.perform(
        post(path)
            .with(user(member.toString()).roles("MEMBER"))
            .with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content(body));
  }

  private static void assertRefused(String code, ThrowingCallable call) {
    assertThatThrownBy(call)
        .isInstanceOfSatisfying(
            DomainProblemException.class, refused -> assertThat(refused.code()).isEqualTo(code));
  }

  private UUID member(int daysAgo) {
    UUID id = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO member_account (id, email, nickname, created_at)"
            + " VALUES (?, ?, ?, now() - make_interval(days => ?))",
        id,
        id + "@example.com",
        "guard-" + id.toString().substring(0, 8),
        daysAgo);
    return id;
  }
}
