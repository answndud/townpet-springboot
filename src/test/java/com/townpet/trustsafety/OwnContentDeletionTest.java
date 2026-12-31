package com.townpet.trustsafety;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.townpet.common.ModeratedContent;
import com.townpet.identity.MfaTestSupport;
import com.townpet.notification.api.NotificationEvent;
import com.townpet.support.PostgresSpringTest;
import jakarta.servlet.http.Cookie;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@PostgresSpringTest
@RecordApplicationEvents
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class OwnContentDeletionTest {
  private static final String CARE =
      "care_request (id, requester_member_id, title, description, location, starts_at, ends_at, status, created_at, updated_at)"
          + " VALUES (?, ?, '지울 돌봄', 'd', 'l', '2100-01-01Z', '2100-01-02Z', 'OPEN', now(), now())";

  @Autowired MockMvc mockMvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired List<ModeratedContent> contents;
  @Autowired ApplicationEvents events;
  private Cookie moderator;

  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      value = {
        "MARKETPLACE | /api/v1/marketplace/listings/ | market_listing (id, owner_member_id, kind, title, description, price_krw) VALUES (?, ?, 'SELL', '지울 글', 'd', 1000)",
        "ADOPTION | /api/v1/adoptions/ | adoption_listing (id, publisher_member_id, title, description, species) VALUES (?, ?, '지울 글', 'd', 'DOG')",
        "LOST_FOUND | /api/v1/lost-found/alerts/ | lost_found_alert (id, reporter_member_id, kind, title, description, last_seen_at, approx_location) VALUES (?, ?, 'LOST', '지울 글', 'd', '2026-01-01Z', 'POINT(127 37)')",
        "GATHERING | /api/v1/gatherings/ | gathering (id, host_member_id, title, description, location, starts_at, capacity, status, created_at) VALUES (?, ?, '지울 글', 'd', 'l', '2100-01-01Z', 5, 'ACTIVE', now())",
        "CARE_REQUEST | /api/v1/care/requests/ | care_request (id, requester_member_id, title, description, location, starts_at, ends_at, status, created_at, updated_at) VALUES (?, ?, '지울 글', 'd', 'l', '2100-01-01Z', '2100-01-02Z', 'OPEN', now(), now())",
        "VOLUNTEER | /api/v1/volunteer/ | volunteer_opportunity (id, publisher_member_id, title, description, organization, location, starts_at, capacity, status) VALUES (?, ?, '지울 글', 'd', 'o', 'l', '2100-01-01Z', 5, 'OPEN')"
      })
  void onlyTheAuthorDeletesAPostAndNobodyBringsItBack(String kind, String path, String insert)
      throws Exception {
    UUID author = member();
    UUID post = insert(insert, author);
    List<String> parts =
        List.of("MARKETPLACE", "ADOPTION", "LOST_FOUND").contains(kind)
            ? List.of("comments", "attachments")
            : List.of("comments");
    for (String part : parts) {
      mockMvc
          .perform(get("/api/v1/contents/" + kind + "/" + post + "/" + part))
          .andExpect(status().isOk());
    }
    assertThat(inFeed(post)).isTrue();

    remove(member(), kind, post).andExpect(status().isForbidden());
    mockMvc.perform(get(path + post)).andExpect(status().isOk());
    remove(author, kind, post).andExpect(status().isNoContent());

    mockMvc.perform(get(path + post)).andExpect(status().isNotFound());
    mockMvc
        .perform(get(path + post).with(user(author.toString()).roles("MEMBER")))
        .andExpect(status().isNotFound());
    for (String part : parts) {
      mockMvc
          .perform(get("/api/v1/contents/" + kind + "/" + post + "/" + part))
          .andExpect(status().isNotFound());
    }
    assertThat(inFeed(post)).isFalse();
    remove(author, kind, post).andExpect(status().isNotFound());

    // The operators still read it from a report, but it is not among the posts they can bring back.
    ModeratedContent moderated =
        contents.stream().filter(item -> item.kind().equals(kind)).findFirst().orElseThrow();
    ModeratedContent.Item kept = moderated.find(post).orElseThrow();
    assertThat(kept.title()).isEqualTo("지울 글");
    mockMvc
        .perform(get("/api/admin/moderation/content").cookie(moderator()))
        .andExpect(status().isOk())
        .andExpect(content().string(Matchers.not(Matchers.containsString(post.toString()))));
    mockMvc
        .perform(
            patch("/api/admin/moderation/content/" + kind + "/" + post + "/visibility")
                .cookie(moderator())
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"visible\":true,\"reason\":\"r\"}"))
        .andExpect(status().isOk());
    Instant hiddenAt = kept.hiddenAt();
    assertThat(hiddenAt).isNotNull();
    assertThat(moderated.showAllBy(author, List.of(hiddenAt))).isZero();
    mockMvc.perform(get(path + post)).andExpect(status().isNotFound());
  }

  @Test
  void whoeverWaitedOrJoinedIsTold() throws Exception {
    UUID author = member();
    UUID joined = member();
    UUID gathering =
        insert(
            "gathering (id, host_member_id, title, description, location, starts_at, capacity, status, created_at) VALUES (?, ?, '지울 모임', 'd', 'l', '2100-01-01Z', 5, 'ACTIVE', now())",
            author);
    jdbc.update(
        "INSERT INTO gathering_participant (id, gathering_id, member_id, joined_at) VALUES (gen_random_uuid(), ?, ?, now())",
        gathering,
        joined);
    UUID applied = member();
    UUID withdrawn = member();
    UUID care = insert(CARE, author);
    apply(care, applied, "PENDING");
    apply(care, withdrawn, "WITHDRAWN");

    remove(author, "GATHERING", gathering).andExpect(status().isNoContent());
    remove(author, "CARE_REQUEST", care).andExpect(status().isNoContent());

    List<NotificationEvent> told = events.stream(NotificationEvent.class).toList();
    assertThat(told).extracting(NotificationEvent::recipientMemberId).containsExactly(joined, applied);
    assertThat(told).extracting(NotificationEvent::type).containsExactly("GATHERING", "CARE");
    assertThat(told.getFirst().body()).contains("지울 모임");
  }

  @Test
  void anAgreedCareHasToBeCalledOffFirst() throws Exception {
    UUID author = member();
    UUID care = insert(CARE, author);
    UUID assignment = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO care_assignment (id, request_id, caregiver_member_id, status, created_at, updated_at) VALUES (?, ?, ?, 'MATCHED', now(), now())",
        assignment,
        care,
        member());
    jdbc.update("UPDATE care_request SET status = 'MATCHED' WHERE id = ?", care);

    remove(author, "CARE_REQUEST", care)
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("CONTENT_IN_PROGRESS"));
    jdbc.update("UPDATE care_assignment SET status = 'COMPLETED' WHERE id = ?", assignment);
    remove(author, "CARE_REQUEST", care).andExpect(status().isNoContent());
  }

  @Test
  void whatAModeratorHidIsNotTheAuthorsToDelete() throws Exception {
    UUID author = member();
    UUID care = insert(CARE, author);
    jdbc.update("UPDATE care_request SET hidden_at = now() WHERE id = ?", care);
    remove(author, "CARE_REQUEST", care).andExpect(status().isNotFound());
    remove(author, "HOSPITAL_REVIEW", care).andExpect(status().isNotFound());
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

  private boolean inFeed(UUID post) {
    return Boolean.TRUE.equals(
        jdbc.queryForObject(
            "SELECT EXISTS (SELECT 1 FROM townpet_public_feed_item WHERE source_id = ?)",
            Boolean.class,
            post));
  }

  private ResultActions remove(UUID member, String kind, UUID post) throws Exception {
    return mockMvc.perform(
        delete("/api/v1/contents/" + kind + "/" + post)
            .with(user(member.toString()).roles("MEMBER"))
            .with(csrf()));
  }

  private void apply(UUID request, UUID applicant, String status) {
    jdbc.update(
        "INSERT INTO care_application (id, request_id, applicant_member_id, message, status, created_at, updated_at) VALUES (gen_random_uuid(), ?, ?, 'm', ?, now(), now())",
        request,
        applicant,
        status);
  }

  private UUID insert(String into, UUID author) {
    UUID id = UUID.randomUUID();
    jdbc.update("INSERT INTO " + into, id, author);
    return id;
  }

  private UUID member() {
    UUID id = UUID.randomUUID();
    String name = "m" + id.toString().substring(0, 12);
    jdbc.update(
        "INSERT INTO member_account (id, email, nickname) VALUES (?, ?, ?)",
        id,
        name + "@example.com",
        name);
    return id;
  }
}
