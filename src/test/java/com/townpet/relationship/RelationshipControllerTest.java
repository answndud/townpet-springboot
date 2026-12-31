package com.townpet.relationship;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.townpet.support.PostgresSpringTest;
import jakarta.servlet.http.Cookie;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

@PostgresSpringTest
class RelationshipControllerTest {
  @Autowired MockMvc mockMvc;
  @Autowired JdbcTemplate jdbc;

  @BeforeEach
  void resetState() {
    jdbc.update("DELETE FROM relationship_follow");
    jdbc.update("DELETE FROM relationship_block");
  }

  @Test
  void followAndBlockAreIdempotentAndSelfTargetIsRejected() throws Exception {
    Cookie viewer = login("demo-member-1@townpet.local");
    Cookie target = login("demo-member-2@townpet.local");
    UUID targetId = memberId(target);

    mockMvc
        .perform(get("/api/v1/members/{id}/relationship", targetId).cookie(viewer))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.following").value(false))
        .andExpect(jsonPath("$.blocking").value(false));
    set(viewer, targetId, true, false);
    set(viewer, targetId, true, false);
    org.assertj.core.api.Assertions.assertThat(
            jdbc.queryForObject("SELECT COUNT(*) FROM relationship_follow", Integer.class))
        .isEqualTo(1);
    set(viewer, targetId, true, true);
    org.assertj.core.api.Assertions.assertThat(
            jdbc.queryForObject("SELECT COUNT(*) FROM relationship_follow", Integer.class))
        .isEqualTo(0);
    org.assertj.core.api.Assertions.assertThat(
            jdbc.queryForObject("SELECT COUNT(*) FROM relationship_block", Integer.class))
        .isEqualTo(1);
    set(viewer, targetId, false, false);
    mockMvc
        .perform(
            put("/api/v1/members/{id}/relationship", memberId(viewer))
                .cookie(viewer)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"following\":true,\"blocking\":false}"))
        .andExpect(status().isBadRequest());
    mockMvc
        .perform(get("/api/v1/members/{id}/relationship", UUID.randomUUID()).cookie(viewer))
        .andExpect(status().isNotFound());
  }

  @Test
  void aMemberListsAndUndoesFollowsAndBlocks() throws Exception {
    Cookie viewer = login("demo-member-1@townpet.local");
    UUID followed = memberId(login("demo-member-2@townpet.local"));
    UUID blocked = memberId(login("demo-member-3@townpet.local"));
    set(viewer, followed, true, false);
    set(viewer, blocked, false, true);

    list(viewer, false)
        .andExpect(jsonPath("$.items.length()").value(1))
        .andExpect(jsonPath("$.items[0].memberId").value(followed.toString()))
        .andExpect(jsonPath("$.items[0].nickname").isNotEmpty());
    list(viewer, true).andExpect(jsonPath("$.items[0].memberId").value(blocked.toString()));

    // A block outlives the other account, and must still be undone.
    jdbc.update("UPDATE member_account SET deleted_at = now() WHERE id = ?", blocked);
    try {
      set(viewer, blocked, false, false);
    } finally {
      jdbc.update("UPDATE member_account SET deleted_at = NULL WHERE id = ?", blocked);
    }
    list(viewer, true).andExpect(jsonPath("$.items").isEmpty());
  }

  private org.springframework.test.web.servlet.ResultActions list(Cookie viewer, boolean blocked)
      throws Exception {
    return mockMvc
        .perform(get("/api/v1/members/me/relationships").param("blocked", "" + blocked).cookie(viewer))
        .andExpect(status().isOk());
  }

  @Test
  void concurrentFollowRequestsStayUniqueAndPrincipalStateIsIsolated() throws Exception {
    Cookie viewer = login("demo-member-1@townpet.local");
    Cookie target = login("demo-member-2@townpet.local");
    UUID targetId = memberId(target);
    ExecutorService executor = Executors.newFixedThreadPool(2);
    try {
      Future<Integer> first = executor.submit(() -> relationshipStatus(viewer, targetId));
      Future<Integer> second = executor.submit(() -> relationshipStatus(viewer, targetId));
      org.assertj.core.api.Assertions.assertThat(first.get()).isEqualTo(200);
      org.assertj.core.api.Assertions.assertThat(second.get()).isEqualTo(200);
    } finally {
      executor.shutdownNow();
    }
    org.assertj.core.api.Assertions.assertThat(
            jdbc.queryForObject("SELECT COUNT(*) FROM relationship_follow", Integer.class))
        .isEqualTo(1);
    mockMvc
        .perform(
            get(
                    "/api/v1/members/{id}/relationship",
                    UUID.fromString("00000000-0000-4000-8000-000000000201"))
                .cookie(target))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.following").value(false))
        .andExpect(jsonPath("$.blocking").value(false));
  }

  @Test
  void concurrentFollowAndBlockRequestsNeverLeaveBothRelationshipRows() throws Exception {
    Cookie viewer = login("demo-member-1@townpet.local");
    Cookie target = login("demo-member-2@townpet.local");
    UUID targetId = memberId(target);
    CountDownLatch start = new CountDownLatch(1);
    ExecutorService executor = Executors.newFixedThreadPool(2);
    try {
      Future<Integer> follow =
          executor.submit(
              () -> {
                start.await();
                return relationshipStatus(viewer, targetId);
              });
      Future<Integer> block =
          executor.submit(
              () -> {
                start.await();
                return relationshipBlockStatus(viewer, targetId);
              });
      start.countDown();
      org.assertj.core.api.Assertions.assertThat(follow.get()).isEqualTo(200);
      org.assertj.core.api.Assertions.assertThat(block.get()).isEqualTo(200);
    } finally {
      executor.shutdownNow();
    }
    Integer followRows =
        jdbc.queryForObject(
            "SELECT COUNT(*) FROM relationship_follow WHERE follower_member_id = ? AND followed_member_id = ?",
            Integer.class,
            memberId(viewer),
            targetId);
    Integer blockRows =
        jdbc.queryForObject(
            "SELECT COUNT(*) FROM relationship_block WHERE blocker_member_id = ? AND blocked_member_id = ?",
            Integer.class,
            memberId(viewer),
            targetId);
    int followCount = Objects.requireNonNull(followRows);
    int blockCount = Objects.requireNonNull(blockRows);
    org.assertj.core.api.Assertions.assertThat(followCount + blockCount).isEqualTo(1);
  }

  private int relationshipStatus(Cookie session, UUID targetId) throws Exception {
    return mockMvc
        .perform(
            put("/api/v1/members/{id}/relationship", targetId)
                .cookie(session)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"following\":true,\"blocking\":false}"))
        .andReturn()
        .getResponse()
        .getStatus();
  }

  private int relationshipBlockStatus(Cookie session, UUID targetId) throws Exception {
    return mockMvc
        .perform(
            put("/api/v1/members/{id}/relationship", targetId)
                .cookie(session)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"following\":false,\"blocking\":true}"))
        .andReturn()
        .getResponse()
        .getStatus();
  }

  private void set(Cookie session, UUID targetId, boolean following, boolean blocking)
      throws Exception {
    mockMvc
        .perform(
            put("/api/v1/members/{id}/relationship", targetId)
                .cookie(session)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"following\":" + following + ",\"blocking\":" + blocking + "}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.following").value(following && !blocking))
        .andExpect(jsonPath("$.blocking").value(blocking));
  }

  private Cookie login(String email) throws Exception {
    MvcResult result =
        mockMvc
            .perform(
                org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(
                        "/api/v1/auth/sessions")
                    .with(csrf())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"email\":\"" + email + "\",\"password\":\"townpet-demo-123!\"}"))
            .andExpect(status().isCreated())
            .andReturn();
    return Objects.requireNonNull(result.getResponse().getCookie("SESSION"));
  }

  private UUID memberId(Cookie session) throws Exception {
    MvcResult result =
        mockMvc
            .perform(get("/api/v1/members/me").cookie(session))
            .andExpect(status().isOk())
            .andReturn();
    return UUID.fromString(
        new com.fasterxml.jackson.databind.ObjectMapper()
            .readTree(result.getResponse().getContentAsString())
            .path("id")
            .asText());
  }
}
