package com.townpet.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.townpet.support.PostgresSpringTest;
import jakarta.servlet.http.Cookie;
import java.time.Clock;
import java.util.Objects;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@PostgresSpringTest
class GuestBlockTest {
  private static final String BLOCKS = "/api/admin/guest-blocks";
  private static Cookie moderatorSession;

  @Autowired MockMvc mockMvc;
  @Autowired JdbcTemplate jdbc;

  @AfterEach
  void unblockAll() {
    jdbc.update("DELETE FROM guest_block WHERE id IS NOT NULL");
  }

  @Test
  void aBlockedGuestCannotWriteOrEditFromTheSamePlaceButOthersCan() throws Exception {
    String post = writePost("203.0.113.7");
    String comment = JsonPath.read(comment("203.0.113.7", post).andExpect(status().isCreated())
        .andReturn().getResponse().getContentAsString(), "$.id");

    block("COMMENT", comment).andExpect(status().isNoContent());

    guest(post("/api/guest/posts"), "203.0.113.7", newPost())
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("GUEST_BLOCKED"));
    comment("203.0.113.7", post)
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("GUEST_BLOCKED"));
    guest(
            patch("/api/guest/posts/" + post),
            "203.0.113.7",
            "{\"password\":\"guest-password\",\"title\":\"광고\",\"body\":\"광고\",\"version\":0}")
        .andExpect(status().isForbidden());
    writePost("203.0.113.8");

    String list =
        asModerator(get(BLOCKS), "")
            .andExpect(jsonPath("$.length()").value(1))
            .andExpect(jsonPath("$[0].title").value("비회원 댓글"))
            .andReturn()
            .getResponse()
            .getContentAsString();
    assertThat(list).doesNotContain("203.0.113.7", senderOf(post));
    String id = JsonPath.read(list, "$[0].id");
    asModerator(delete(BLOCKS + "/" + id), "").andExpect(status().isNoContent());
    writePost("203.0.113.7");
    assertThat(
            jdbc.queryForList(
                "SELECT action FROM moderation_action WHERE target_id = CAST(? AS uuid)"
                    + " ORDER BY created_at",
                String.class,
                comment))
        .containsExactly("GUEST_BLOCKED", "GUEST_UNBLOCKED");
  }

  @Test
  void theBlockHoldsWithinOneIpv6NetworkAndEndsAfterSevenDays() throws Exception {
    String post = writePost("2001:db8:1:2::10");
    block("PUBLICATION", post).andExpect(status().isNoContent());

    guest(post("/api/guest/posts"), "2001:db8:1:2:aaaa::1", newPost())
        .andExpect(status().isForbidden());
    writePost("2001:db8:1:3::10");
    assertThat(
            jdbc.queryForObject(
                "SELECT expires_at - created_at = interval '7 days' FROM guest_block",
                Boolean.class))
        .isTrue();

    jdbc.update("UPDATE guest_block SET expires_at = now() - interval '1 minute'");
    writePost("2001:db8:1:2:aaaa::1");
  }

  @Test
  void onlyAHashIsKeptAndOnlyForThirtyDays() throws Exception {
    String old = writePost("203.0.113.20");
    String recent = writePost("203.0.113.20");
    assertThat(senderOf(old)).hasSize(43).isEqualTo(senderOf(recent)).doesNotContain("203.0.113");
    jdbc.update(
        "UPDATE guest_author SET created_at = now() - interval '31 days' WHERE id ="
            + " (SELECT guest_author_id FROM publication WHERE id = CAST(? AS uuid))",
        old);

    new GuestSenderCleanup(jdbc, Clock.systemUTC()).deleteExpired();

    assertThat(senderOf(old)).isNull();
    assertThat(senderOf(recent)).isNotNull();
    block("PUBLICATION", old)
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("SENDER_UNKNOWN"));
  }

  private String senderOf(String post) {
    return jdbc.queryForObject(
        "SELECT sender_key FROM guest_content_sender WHERE id = CAST(? AS uuid)",
        String.class,
        post);
  }

  private static String newPost() {
    return "{\"password\":\"guest-password\",\"title\":\"비회원 글\",\"body\":\"본문\"}";
  }

  private String writePost(String address) throws Exception {
    return JsonPath.read(
        guest(post("/api/guest/posts"), address, newPost())
            .andExpect(status().isCreated())
            .andReturn()
            .getResponse()
            .getContentAsString(),
        "$.id");
  }

  private ResultActions comment(String address, String post) throws Exception {
    return guest(
        post("/api/guest/posts/" + post + "/comments"),
        address,
        "{\"password\":\"guest-password\",\"body\":\"비회원 댓글\"}");
  }

  private ResultActions guest(MockHttpServletRequestBuilder request, String address, String body)
      throws Exception {
    return mockMvc.perform(
        request
            .with(csrf())
            .with(
                raw -> {
                  raw.setRemoteAddr(address);
                  return raw;
                })
            .contentType(MediaType.APPLICATION_JSON)
            .content(body));
  }

  private ResultActions block(String kind, String id) throws Exception {
    return asModerator(
        post(BLOCKS), "{\"kind\":\"%s\",\"contentId\":\"%s\"}".formatted(kind, id));
  }

  private ResultActions asModerator(MockHttpServletRequestBuilder request, String body)
      throws Exception {
    return mockMvc.perform(
        request
            .cookie(moderator())
            .with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content(body));
  }

  /** A moderator can set up the second factor only once, so the tests share the session. */
  private Cookie moderator() throws Exception {
    if (moderatorSession == null) {
      Cookie session =
          mockMvc
              .perform(
                  post("/api/v1/auth/sessions")
                      .with(csrf())
                      .contentType(MediaType.APPLICATION_JSON)
                      .content(
                          "{\"email\":\"demo-moderator@townpet.local\",\"password\":\"townpet-demo-123!\"}"))
              .andReturn()
              .getResponse()
              .getCookie("SESSION");
      moderatorSession = MfaTestSupport.completeEnrollment(mockMvc, Objects.requireNonNull(session));
    }
    return moderatorSession;
  }
}
