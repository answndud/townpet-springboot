package com.townpet.trustsafety;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.townpet.identity.MfaTestSupport;
import com.townpet.support.PostgresSpringTest;
import com.townpet.support.SentNotifications;
import jakarta.servlet.http.Cookie;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

@PostgresSpringTest
class ContentModerationControllerTest {
  private static final UUID AUTHOR = UUID.fromString("00000000-0000-4000-8000-000000000201");
  private static final UUID MODERATOR = UUID.fromString("00000000-0000-4000-8000-000000000204");

  private static @Nullable Cookie moderatorSession;

  @Autowired MockMvc mockMvc;
  @Autowired JdbcTemplate jdbc;

  /** The addresses are the list and the page of one post; every kind starts with a public post. */
  private record Kind(String name, UUID id, String list) {}

  @Test
  void everyKindDisappearsWhileHiddenAndComesBackUnchanged() throws Exception {
    Cookie moderator = moderator();
    for (Kind kind : posts()) {
      assertShown(kind, true);

      setVisible(moderator, kind, false);

      assertShown(kind, false);
      String listed = "$[?(@.id == '" + kind.id() + "')]";
      mockMvc
          .perform(get("/api/admin/moderation/content").cookie(moderator))
          .andExpect(jsonPath(listed + ".kind").value(kind.name()))
          .andExpect(jsonPath(listed + ".reason").value("광고"));

      setVisible(moderator, kind, true);

      assertShown(kind, true);
      mockMvc
          .perform(get("/api/admin/moderation/content").cookie(moderator))
          .andExpect(jsonPath(listed).isEmpty());
      assertThat(
              jdbc.queryForList(
                  "SELECT action FROM moderation_action WHERE target_type = ? AND target_id = ?"
                      + " AND actor_member_id = ? AND target_member_id = ? ORDER BY created_at",
                  String.class,
                  kind.name(),
                  kind.id(),
                  MODERATOR,
                  AUTHOR))
          .containsExactlyInAnyOrder("HIDE", "MAKE_VISIBLE");
    }
  }

  @Test
  void nobodyCanJoinAHiddenGathering() throws Exception {
    Kind gathering =
        posts().stream().filter(kind -> kind.name().equals("GATHERING")).findFirst().orElseThrow();
    jdbc.update(
        "UPDATE gathering SET hidden_at = CURRENT_TIMESTAMP WHERE id = ?", gathering.id());

    mockMvc
        .perform(
            post(gathering.list() + "/" + gathering.id() + "/participants")
                .cookie(login("demo-member-2@townpet.local"))
                .with(csrf()))
        .andExpect(status().isNotFound());
  }

  @Test
  void aTakenDownGatheringWarnsItsParticipantsWithoutTheReason() throws Exception {
    Kind gathering =
        posts().stream().filter(kind -> kind.name().equals("GATHERING")).findFirst().orElseThrow();
    mockMvc
        .perform(
            post(gathering.list() + "/" + gathering.id() + "/participants")
                .cookie(login("demo-member-3@townpet.local"))
                .with(csrf()))
        .andExpect(status().isOk());

    setVisible(moderator(), gathering, false);

    assertThat(SentNotifications.titles(jdbc, "demo-member-3@townpet.local", "/rules"))
        .containsExactly("참여한 글이 운영자에 의해 내려갔습니다");
    assertThat(
            jdbc.queryForObject(
                "SELECT n.body FROM notification n JOIN member_account m"
                    + " ON m.id = n.recipient_member_id"
                    + " WHERE m.email = 'demo-member-3@townpet.local' AND n.target_path = '/rules'",
                String.class))
        .contains("진행하지 마세요")
        .doesNotContain("광고");
  }

  private void setVisible(Cookie moderator, Kind kind, boolean visible) throws Exception {
    mockMvc
        .perform(
            patch("/api/admin/moderation/content/{kind}/{id}/visibility", kind.name(), kind.id())
                .cookie(moderator)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"visible\":" + visible + ",\"reason\":\"광고\"}"))
        .andExpect(status().isOk());
  }

  /** A moderator can set up the second factor only once, so the tests share the session. */
  private Cookie moderator() throws Exception {
    if (moderatorSession != null) return moderatorSession;
    jdbc.update(
        "UPDATE identity_credential SET password_hash = (SELECT password_hash FROM"
            + " identity_credential WHERE email = ?) WHERE email = ?",
        "demo-member-1@townpet.local",
        "demo-moderator@townpet.local");
    moderatorSession =
        MfaTestSupport.completeEnrollment(mockMvc, login("demo-moderator@townpet.local"));
    return moderatorSession;
  }

  private void assertShown(Kind kind, boolean shown) throws Exception {
    String id = kind.id().toString();
    mockMvc
        .perform(get(kind.list() + "/" + id))
        .andExpect(shown ? status().isOk() : status().isNotFound());
    String list =
        mockMvc
            .perform(get(kind.list()))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    assertThat(list.contains(id)).as(kind.name() + " list").isEqualTo(shown);
    String feed =
        mockMvc
            .perform(get("/api/v1/discovery"))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    assertThat(feed.contains(id)).as(kind.name() + " feed").isEqualTo(shown);
  }

  private List<Kind> posts() {
    return List.of(
        insert(
            "MARKETPLACE",
            "/api/v1/marketplace/listings",
            "INSERT INTO market_listing (id, owner_member_id, kind, title, description)"
                + " VALUES (?, ?, 'SHARE', '제목', '본문')"),
        insert(
            "ADOPTION",
            "/api/v1/adoptions",
            "INSERT INTO adoption_listing (id, publisher_member_id, title, description, species)"
                + " VALUES (?, ?, '제목', '본문', 'dog')"),
        insert(
            "LOST_FOUND",
            "/api/v1/lost-found/alerts",
            "INSERT INTO lost_found_alert (id, reporter_member_id, kind, title, description,"
                + " last_seen_at, approx_location) VALUES (?, ?, 'LOST', '제목', '본문',"
                + " CURRENT_TIMESTAMP, 'POINT(127 37)'::geography)"),
        insert(
            "HOSPITAL_REVIEW",
            "/api/v1/hospital-reviews",
            "INSERT INTO hospital_review (id, author_member_id, hospital_name, address, rating,"
                + " body) VALUES (?, ?, gen_random_uuid()::text, '주소', 5, '본문')"),
        insert(
            "GATHERING",
            "/api/v1/gatherings",
            "INSERT INTO gathering (id, host_member_id, title, description, location, starts_at,"
                + " capacity, status, created_at) VALUES (?, ?, '제목', '본문', '공원',"
                + " CURRENT_TIMESTAMP + interval '1 day', 5, 'ACTIVE', CURRENT_TIMESTAMP)"),
        insert(
            "CARE_REQUEST",
            "/api/v1/care/requests",
            "INSERT INTO care_request (id, requester_member_id, title, description, location,"
                + " starts_at, ends_at, status, created_at, updated_at) VALUES (?, ?, '제목', '본문',"
                + " '공원', CURRENT_TIMESTAMP + interval '1 day', CURRENT_TIMESTAMP + interval"
                + " '2 days', 'OPEN', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)"),
        insert(
            "VOLUNTEER",
            "/api/v1/volunteer",
            "INSERT INTO volunteer_opportunity (id, publisher_member_id, title, description,"
                + " organization, location, starts_at, capacity) VALUES (?, ?, '제목', '본문', '단체',"
                + " '공원', CURRENT_TIMESTAMP + interval '1 day', 5)"));
  }

  private Kind insert(String name, String list, String sql) {
    UUID id = UUID.randomUUID();
    jdbc.update(sql, id, AUTHOR);
    return new Kind(name, id, list);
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
