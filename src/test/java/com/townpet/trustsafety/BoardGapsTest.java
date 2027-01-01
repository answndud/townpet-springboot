package com.townpet.trustsafety;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.townpet.common.ModeratedContent;
import com.townpet.support.PostgresSpringTest;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@PostgresSpringTest
class BoardGapsTest {
  private static final String REVIEW =
      "{\"hospitalName\":\"100% 동물병원\",\"address\":\"마포구 1\",\"rating\":1,\"body\":\"불친절\"}";

  @Autowired private MockMvc mockMvc;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private List<ModeratedContent> contents;

  @Test
  void operatorsStillSeeAReviewThatItsAuthorDeletedAndTheAuthorMayWriteAnother() throws Exception {
    UUID author = member();
    UUID review = created(as(author, post("/api/v1/hospital-reviews"), REVIEW));
    as(author, post("/api/v1/hospital-reviews"), REVIEW).andExpect(status().isConflict());

    as(author, delete("/api/v1/hospital-reviews/" + review), "").andExpect(status().isNoContent());

    mockMvc.perform(get("/api/v1/hospital-reviews/" + review)).andExpect(status().isNotFound());
    ModeratedContent reviews =
        contents.stream().filter(c -> c.kind().equals("HOSPITAL_REVIEW")).findFirst().orElseThrow();
    assertThat(reviews.find(review).orElseThrow().excerpt()).isEqualTo("불친절");
    // Only its author decides about it: an operator cannot publish it again.
    assertThat(reviews.setHidden(review, null)).isFalse();
    created(as(author, post("/api/v1/hospital-reviews"), REVIEW));
  }

  @Test
  void aPercentSignInASearchIsAnOrdinaryLetter() throws Exception {
    UUID author = member();
    created(as(author, post("/api/v1/hospital-reviews"), REVIEW.replace("100% ", "90 ")));
    created(as(author, post("/api/v1/hospital-reviews"), REVIEW.replace("100% ", "80% ")));
    mockMvc
        .perform(get("/api/v1/hospital-reviews").param("hospital", "0%"))
        .andExpect(jsonPath("$.items[?(@.hospitalName == '80%% 동물병원')]").exists())
        .andExpect(jsonPath("$.items[?(@.hospitalName == '90 동물병원')]").doesNotExist());

    created(
        as(author, post("/api/v1/publications"), "{\"type\":\"FREE_BOARD\",\"title\":\"반값\",\"body\":\"50% 할인\"}"));
    created(
        as(author, post("/api/v1/publications"), "{\"type\":\"FREE_BOARD\",\"title\":\"정가\",\"body\":\"500원\"}"));
    String found =
        mockMvc
            .perform(get("/api/v1/discovery").param("query", "50%"))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString(StandardCharsets.UTF_8);
    assertThat(found).contains("반값").doesNotContain("정가");
    mockMvc.perform(get("/api/v1/local-resources").param("query", "%")).andExpect(jsonPath("$").isEmpty());
  }

  @Test
  void anAcceptedVolunteerMayCancelUntilItStartsAndThePublisherIsTold() throws Exception {
    UUID publisher = member();
    UUID volunteer = member();
    UUID id = opportunity(publisher);
    String own = "/api/v1/volunteer/" + id + "/applications/me";
    accept(publisher, volunteer, id);

    jdbc.update("UPDATE volunteer_opportunity SET starts_at = now() - interval '1 minute' WHERE id = ?", id);
    as(volunteer, delete(own), "").andExpect(status().isConflict());
    jdbc.update("UPDATE volunteer_opportunity SET starts_at = now() + interval '1 day' WHERE id = ?", id);
    as(volunteer, delete(own), "").andExpect(status().isNoContent());

    mockMvc
        .perform(get("/api/v1/volunteer/" + id))
        .andExpect(jsonPath("$.status").value("OPEN"));
    org.awaitility.Awaitility.await()
        .untilAsserted(
            () ->
                assertThat(
                        jdbc.queryForObject(
                            "SELECT count(*) FROM notification WHERE recipient_member_id = ?"
                                + " AND title = '수락한 봉사자가 신청을 취소했습니다'",
                            Integer.class,
                            publisher))
                    .isEqualTo(1));
  }

  @Test
  void aPlanChangesAtMostTenTimesAnHour() throws Exception {
    UUID publisher = member();
    UUID id = opportunity(publisher);
    for (int version = 0; version < 10; version++) {
      as(publisher, put("/api/v1/volunteer/" + id), plan("장소 " + version, version))
          .andExpect(status().isOk());
    }
    as(publisher, put("/api/v1/volunteer/" + id), plan("장소", 10))
        .andExpect(status().isTooManyRequests());
  }

  @Test
  void theReasonForEndingASearchIsCheckedLikeAPost() throws Exception {
    UUID owner = member();
    UUID alert = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO lost_found_alert (id, reporter_member_id, kind, title, description, last_seen_at,"
            + " neighborhood_id) SELECT ?, ?, 'LOST', '찾아요', '흰 개', now(), id FROM neighborhood LIMIT 1",
        alert,
        owner);
    jdbc.update("INSERT INTO banned_word (word) VALUES ('금지단어') ON CONFLICT DO NOTHING");
    String path = "/api/v1/lost-found/alerts/" + alert + "/status";
    as(owner, patch(path), "{\"status\":\"CLOSED\",\"closeReason\":\"금지 단어 놀러 오세요\"}")
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("BANNED_WORD"));
    // A found pet can be marked while writing is off, but the search cannot be opened again.
    jdbc.update("UPDATE posting_setting SET member_writing_enabled = FALSE");
    try {
      as(owner, patch(path), "{\"status\":\"CLOSED\",\"closeReason\":\"찾기를 마칩니다\"}")
          .andExpect(status().isOk());
      as(owner, patch(path), "{\"status\":\"ACTIVE\",\"reopenReason\":\"다시 찾습니다\"}")
          .andExpect(status().isForbidden());
    } finally {
      jdbc.update("UPDATE posting_setting SET member_writing_enabled = TRUE");
    }
  }

  @Test
  void suggestionsLeaveOutBlockedMembers() throws Exception {
    UUID author = member();
    UUID reader = member();
    UUID post =
        created(as(author, post("/api/v1/publications"), "{\"type\":\"FREE_BOARD\",\"title\":\"새 글\",\"body\":\"본문\"}"));
    jdbc.update(
        "INSERT INTO relationship_block (id, blocker_member_id, blocked_member_id, created_at)"
            + " VALUES (gen_random_uuid(), ?, ?, now())",
        reader,
        author);
    String mine = "$[?(@.id == '" + post + "')]";
    mockMvc.perform(get("/api/posts/suggestions")).andExpect(jsonPath(mine).exists());
    as(reader, get("/api/posts/suggestions"), "").andExpect(jsonPath(mine).doesNotExist());
  }

  private UUID opportunity(UUID publisher) throws Exception {
    return created(as(publisher, post("/api/v1/volunteer"), plan("마포", 0)));
  }

  private static String plan(String location, int version) {
    return "{\"title\":\"봉사\",\"description\":\"도움\",\"organization\":\"센터\",\"location\":\""
        + location
        + "\",\"startsAt\":\""
        + Instant.now().plusSeconds(86_400)
        + "\",\"capacity\":1,\"version\":"
        + version
        + "}";
  }

  private void accept(UUID publisher, UUID volunteer, UUID id) throws Exception {
    String applications = "/api/v1/volunteer/" + id + "/applications";
    as(volunteer, post(applications), "{\"message\":\"할게요\"}").andExpect(status().isCreated());
    UUID application =
        jdbc.queryForObject("SELECT id FROM volunteer_application WHERE opportunity_id = ?", UUID.class, id);
    as(publisher, patch(applications + "/" + application), "{\"status\":\"ACCEPTED\"}")
        .andExpect(status().isOk());
  }

  private ResultActions as(UUID member, MockHttpServletRequestBuilder request, String body)
      throws Exception {
    return mockMvc.perform(
        request
            .with(user(member.toString()).roles("MEMBER"))
            .with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content(body));
  }

  private static UUID created(ResultActions result) throws Exception {
    return UUID.fromString(
        JsonPath.read(
            result.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id"));
  }

  private UUID member() {
    UUID id = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO member_account (id, email, nickname, created_at) VALUES (?, ?, ?, now() - interval '30 days')",
        id,
        id + "@example.com",
        "회원" + id.toString().substring(0, 8));
    return id;
  }
}
