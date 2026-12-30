package com.townpet.engagement;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.townpet.support.PostgresSpringTest;
import com.townpet.support.SentNotifications;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@PostgresSpringTest
class ContentCommentsTest {
  private static final UUID OWNER = UUID.fromString("00000000-0000-4000-8000-000000000201");
  private static final UUID OTHER = UUID.fromString("00000000-0000-4000-8000-000000000202");

  @Autowired MockMvc mockMvc;
  @Autowired JdbcTemplate jdbc;

  private UUID listing;
  private String comments;

  @BeforeEach
  void createListing() {
    jdbc.update("DELETE FROM relationship_block WHERE blocker_member_id = ?", OWNER);
    listing = UUID.randomUUID();
    comments = "/api/v1/contents/MARKETPLACE/" + listing + "/comments";
    jdbc.update(
        "INSERT INTO market_listing (id, owner_member_id, kind, title, description)"
            + " VALUES (?, ?, 'SHARE', '나눔', '설명')",
        listing,
        OWNER);
  }

  @Test
  void aPostTakesCommentsAndRepliesOnItsOwnPage() throws Exception {
    UUID gathering = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO gathering (id, host_member_id, title, description, location, starts_at,"
            + " capacity) VALUES (?, ?, '산책', '설명', '장소', now() + interval '2 days', 5)",
        gathering,
        OWNER);
    String gatheringComments = "/api/v1/contents/GATHERING/" + gathering + "/comments";

    String question = write(comments, OTHER, "{\"body\":\"아직 있나요?\"}");
    write(comments, OWNER, "{\"body\":\"네\",\"parentCommentId\":\"" + question + "\"}");
    mockMvc
        .perform(
            post("/api/guest/contents/MARKETPLACE/" + listing + "/comments")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"password\":\"guest-password\",\"body\":\"비회원 문의\"}"))
        .andExpect(status().isCreated());
    write(gatheringComments, OTHER, "{\"body\":\"참여할게요\"}");

    mockMvc
        .perform(get(comments))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items.length()").value(3))
        .andExpect(jsonPath("$.items[1].parentCommentId").value(question));
    mockMvc.perform(get(gatheringComments)).andExpect(jsonPath("$.items.length()").value(1));
    mockMvc
        .perform(get("/api/v1/contents/HOSPITAL_REVIEW/" + listing + "/comments"))
        .andExpect(status().isNotFound());
    // A comment cannot be reached through another post.
    mockMvc
        .perform(
            as(OTHER, delete(gatheringComments + "/" + question)).content("{\"version\":0}"))
        .andExpect(status().isNotFound());
    mockMvc
        .perform(get("/api/v1/discovery"))
        .andExpect(
            jsonPath("$.items[?(@.href == '/marketplace/" + listing + "')].commentCount").value(3));

    assertThat(SentNotifications.of(jdbc, "/marketplace/" + listing + "#comments"))
        .containsExactly(
            "demo-member-1@townpet.local COMMENT",
            "demo-member-1@townpet.local COMMENT",
            "demo-member-2@townpet.local REPLY");
  }

  @Test
  void aHiddenFinishedOrBlockedPostTakesNoComments() throws Exception {
    write(comments, OTHER, "{\"body\":\"첫 댓글\"}");

    jdbc.update("UPDATE market_listing SET status = 'CANCELLED' WHERE id = ?", listing);
    mockMvc.perform(get(comments)).andExpect(status().isNotFound());
    mockMvc.perform(as(OWNER, get(comments))).andExpect(status().isOk());

    jdbc.update(
        "UPDATE market_listing SET status = 'AVAILABLE', hidden_at = now() WHERE id = ?", listing);
    mockMvc.perform(as(OWNER, get(comments))).andExpect(status().isNotFound());

    jdbc.update("UPDATE market_listing SET hidden_at = NULL WHERE id = ?", listing);
    jdbc.update(
        "INSERT INTO relationship_block (id, blocker_member_id, blocked_member_id, created_at)"
            + " VALUES (?, ?, ?, now())",
        UUID.randomUUID(),
        OWNER,
        OTHER);
    mockMvc
        .perform(as(OTHER, post(comments)).content("{\"body\":\"차단된 회원\"}"))
        .andExpect(status().isNotFound());
    mockMvc.perform(get(comments)).andExpect(jsonPath("$.items.length()").value(1));
  }

  private String write(String path, UUID member, String body) throws Exception {
    return JsonPath.read(
        mockMvc
            .perform(as(member, post(path)).content(body))
            .andExpect(status().isCreated())
            .andReturn()
            .getResponse()
            .getContentAsString(),
        "$.id");
  }

  private static MockHttpServletRequestBuilder as(
      UUID member, MockHttpServletRequestBuilder request) {
    return request
        .with(user(member.toString()).roles("MEMBER"))
        .with(csrf())
        .contentType(MediaType.APPLICATION_JSON);
  }
}
