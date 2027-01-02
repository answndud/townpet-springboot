package com.townpet.operations;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@PostgresSpringTest
class PostRemovalTest {
  private static final UUID AUTHOR = UUID.fromString("00000000-0000-4000-8000-000000000201");
  private static final UUID OTHER = UUID.fromString("00000000-0000-4000-8000-000000000202");
  private static @Nullable Cookie moderatorSession;

  @Autowired MockMvc mockMvc;
  @Autowired JdbcTemplate jdbc;

  @Test
  void aHiddenPostGoesForGoodWithEverythingAroundItAndNothingElse() throws Exception {
    UUID post = publication("HIDDEN");
    UUID kept = publication("HIDDEN");
    for (UUID id : List.of(post, kept)) {
      comment("publication_id", null, id);
      photo("publication_id", null, id);
      jdbc.update(
          "INSERT INTO engagement_bookmark (id, publication_id, member_id, created_at)"
              + " VALUES (gen_random_uuid(), ?, ?, now())",
          id,
          OTHER);
    }

    remove("PUBLICATION", post).andExpect(status().isNoContent());

    for (String table : List.of("engagement_comment", "upload_asset", "engagement_bookmark")) {
      assertThat(count(table + " WHERE publication_id = ?", post)).as(table).isZero();
      assertThat(count(table + " WHERE publication_id = ?", kept)).as(table).isOne();
    }
    assertThat(count("publication WHERE id = ?", post)).isZero();
    assertThat(count("publication WHERE id = ?", kept)).isOne();
    assertThat(
            count(
                "moderation_action WHERE action = 'ERASE' AND reason = '시험 글'"
                    + " AND target_type = 'PUBLICATION' AND target_member_id = ? AND target_id = ?",
                AUTHOR,
                post))
        .isOne();
    remove("PUBLICATION", post).andExpect(status().isNotFound());
  }

  @Test
  void aPublicPostCanGoAtOnceAndItsAuthorHearsWhy() throws Exception {
    UUID post = publication("ACTIVE");
    UUID byItsAuthor = publication("DELETED");

    remove("PUBLICATION", post).andExpect(status().isNoContent());
    remove("PUBLICATION", byItsAuthor).andExpect(status().isNotFound());

    assertThat(SentNotifications.titles(jdbc, "demo-member-1@townpet.local", "/rules"))
        .contains("쓴 글이 운영자에 의해 삭제되었습니다");
  }

  @Test
  void aCommentGoesForGoodButOneWithAnAnswerOnlyLosesItsText() throws Exception {
    UUID post = publication("ACTIVE");
    UUID answered = comment("publication_id", null, post);
    UUID answer = comment("publication_id", null, post);
    jdbc.update(
        "UPDATE engagement_comment SET parent_comment_id = ? WHERE id = ?", answered, answer);
    UUID hidden = comment("publication_id", null, post);
    jdbc.update(
        "UPDATE engagement_comment SET lifecycle = 'MODERATOR_DELETED' WHERE id = ?", hidden);

    remove("COMMENT", answered).andExpect(status().isNoContent());
    remove("COMMENT", hidden).andExpect(status().isNoContent());

    assertThat(count("engagement_comment WHERE body = '댓글' AND id = ?", answered)).isZero();
    assertThat(
            count("engagement_comment WHERE lifecycle = 'ACTIVE' AND body = '댓글' AND id = ?", answer))
        .isOne();
    assertThat(count("engagement_comment WHERE id = ?", hidden)).isZero();
    remove("COMMENT", answered).andExpect(status().isNotFound());
    remove("COMMENT", hidden).andExpect(status().isNotFound());
    assertThat(SentNotifications.titles(jdbc, "demo-member-2@townpet.local", "/rules"))
        .containsExactly("쓴 댓글이 운영자에 의해 삭제되었습니다");
  }

  @Test
  void aPostWithAnOpenReportStaysUntilTheReportIsSettled() throws Exception {
    UUID post = publication("HIDDEN");
    UUID comment = comment("publication_id", null, post);
    UUID report = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO trust_report (id, reporter_member_id, target_type, target_id, reason)"
            + " VALUES (?, ?, 'COMMENT', ?, 'SPAM')",
        report,
        OTHER,
        comment);

    remove("PUBLICATION", post)
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("OPEN_REPORT"));
    assertThat(count("publication WHERE id = ?", post)).isOne();

    jdbc.update("UPDATE trust_report SET status = 'REVIEWED' WHERE id = ?", report);
    remove("PUBLICATION", post).andExpect(status().isNoContent());
  }

  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      value = {
        "MARKETPLACE | market_listing | (id, owner_member_id, kind, title, description) VALUES (?, ?, 'SHARE', 't', 'd') | /api/v1/marketplace/listings/",
        "ADOPTION | adoption_listing | (id, publisher_member_id, title, description, species) VALUES (?, ?, 't', 'd', 'dog') | /api/v1/adoptions/",
        "GATHERING | gathering | (id, host_member_id, title, description, location, starts_at, capacity, status, created_at) VALUES (?, ?, 't', 'd', 'l', '2100-01-01Z', 5, 'ACTIVE', now()) | /api/v1/gatherings/",
        "CARE_REQUEST | care_request | (id, requester_member_id, title, description, location, starts_at, ends_at, status, created_at, updated_at) VALUES (?, ?, 't', 'd', 'l', '2100-01-01Z', '2100-01-02Z', 'OPEN', now(), now()) | /api/v1/care/requests/",
        "VOLUNTEER | volunteer_opportunity | (id, publisher_member_id, title, description, organization, location, starts_at, capacity, status) VALUES (?, ?, 't', 'd', 'o', 'l', '2100-01-01Z', 5, 'OPEN') | /api/v1/volunteer/",
        "LOST_FOUND | lost_found_alert | (id, reporter_member_id, kind, title, description, last_seen_at, approx_location) VALUES (?, ?, 'LOST', 't', 'd', '2026-01-01Z', 'POINT(127 37)') | /api/v1/lost-found/alerts/",
        "HOSPITAL_REVIEW | hospital_review | (id, author_member_id, hospital_name, address, rating, body) VALUES (?, ?, gen_random_uuid()::text, 'a', 5, 'd') | /api/v1/hospital-reviews/"
      })
  void everyOtherKindLosesItsTextWhetherHiddenOrNot(
      String kind, String table, String insert, String path) throws Exception {
    for (boolean hidden : new boolean[] {true, false}) {
      UUID id = UUID.randomUUID();
      jdbc.update("INSERT INTO " + table + " " + insert, id, AUTHOR);
      // A hospital review takes no comments.
      if (!kind.equals("HOSPITAL_REVIEW")) comment("content_id", kind, id);
      if (hidden) jdbc.update("UPDATE " + table + " SET hidden_at = now() WHERE id = ?", id);

      remove(kind, id).andExpect(status().isNoContent());

      String text = kind.equals("HOSPITAL_REVIEW") ? "body" : "description";
      assertThat(count(table + " WHERE " + text + " = 'd' AND id = ?", id)).isZero();
      assertThat(count("engagement_comment WHERE content_id = ?", id)).isZero();
      mockMvc.perform(get(path + id)).andExpect(status().isNotFound());
      mockMvc
          .perform(get("/api/admin/moderation/content").cookie(moderator()))
          .andExpect(jsonPath("$[?(@.id == '" + id + "')]").isEmpty());
      remove(kind, id).andExpect(status().isNotFound());
    }
  }

  @Test
  void anAlertTakesItsSightingsAndTheirExactPlacesAlong() throws Exception {
    UUID alert = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO lost_found_alert (id, reporter_member_id, kind, title, description,"
            + " last_seen_at, approx_location)"
            + " VALUES (?, ?, 'LOST', 't', 'd', '2026-01-01Z', 'POINT(127 37)')",
        alert,
        AUTHOR);
    UUID first = sighting(alert);
    UUID second = sighting(alert);
    String left =
        "lost_found_sighting_report WHERE (description = 'd' OR exact_location IS NOT NULL)"
            + " AND id = ?";

    remove("SIGHTING", first).andExpect(status().isNoContent());
    assertThat(count(left, first)).isZero();
    assertThat(count(left, second)).isOne();

    remove("LOST_FOUND", alert).andExpect(status().isNoContent());
    assertThat(count(left, second)).isZero();
  }

  private ResultActions remove(String kind, UUID id) throws Exception {
    return mockMvc.perform(
        post("/api/admin/moderation/removals")
            .cookie(moderator())
            .with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content(
                "{\"kind\":\"%s\",\"id\":\"%s\",\"reason\":\"시험 글\"}".formatted(kind, id)));
  }

  private UUID publication(String lifecycle) {
    UUID id = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO publication (id, author_member_id, type, title, body, lifecycle, created_at,"
            + " updated_at, version) VALUES (?, ?, 'FREE_BOARD', 't', 'b', ?, now(), now(), 0)",
        id,
        AUTHOR,
        lifecycle);
    return id;
  }

  private UUID comment(String column, @Nullable String kind, UUID post) {
    UUID id = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO engagement_comment (id, content_kind, "
            + column
            + ", author_member_id, body, lifecycle, created_at, updated_at, version)"
            + " VALUES (?, ?, ?, ?, '댓글', 'ACTIVE', now(), now(), 0)",
        id,
        kind,
        post,
        OTHER);
    return id;
  }

  private void photo(String column, @Nullable String kind, UUID post) {
    jdbc.update(
        "INSERT INTO upload_asset (id, owner_member_id, object_key, checksum_sha256, content_type,"
            + " byte_size, status, content_kind, "
            + column
            + ", expires_at, created_at, updated_at) VALUES (gen_random_uuid(), ?, ?, ?,"
            + " 'image/png', 10, 'ATTACHED', ?, ?, now(), now(), now())",
        AUTHOR,
        "uploads/" + UUID.randomUUID(),
        "0".repeat(64),
        kind,
        post);
  }

  private UUID sighting(UUID alert) {
    UUID id = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO lost_found_sighting_report (id, alert_id, reporter_member_id, seen_at,"
            + " description, approx_location, exact_location, visibility, created_at)"
            + " VALUES (?, ?, ?, '2026-01-02Z', 'd', 'POINT(127 37)', 'POINT(127.01 37.01)',"
            + " 'OWNER_ONLY_EXACT', now())",
        id,
        alert,
        OTHER);
    return id;
  }

  private int count(String from, Object... values) {
    return Objects.requireNonNull(
        jdbc.queryForObject("SELECT COUNT(*) FROM " + from, Integer.class, values));
  }

  /** A moderator can set up the second factor only once, so the tests share the session. */
  private Cookie moderator() throws Exception {
    if (moderatorSession != null) return moderatorSession;
    Cookie session =
        Objects.requireNonNull(
            mockMvc
                .perform(
                    post("/api/v1/auth/sessions")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                            "{\"email\":\"demo-moderator@townpet.local\","
                                + "\"password\":\"townpet-demo-123!\"}"))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getCookie("SESSION"));
    moderatorSession = MfaTestSupport.completeEnrollment(mockMvc, session);
    return moderatorSession;
  }
}
