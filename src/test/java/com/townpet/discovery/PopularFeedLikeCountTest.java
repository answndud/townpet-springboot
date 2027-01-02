package com.townpet.discovery;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.townpet.identity.MfaTestSupport;
import com.townpet.support.PostgresSpringTest;
import jakarta.servlet.http.Cookie;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.lang.Nullable;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** Compares the counter-backed popular lists with an aggregate over the likes themselves. */
@PostgresSpringTest
class PopularFeedLikeCountTest {
  private static final UUID VIEWER = UUID.fromString("00000000-0000-4000-8000-000000000201");
  private static final UUID BLOCKED = UUID.fromString("00000000-0000-4000-8000-000000000202");
  private static final int LIKERS = 40;
  private static final String DOG =
      " AND EXISTS (SELECT 1 FROM content_animal_community c WHERE c.content_id = p.id "
          + "AND c.animal_code = 'DOG')";
  private static final String RECOUNT =
      "(SELECT publication_id, count(*) AS n FROM engagement_reaction WHERE type = 'LIKE' "
          + "GROUP BY publication_id) r";

  @Autowired MockMvc mockMvc;
  @Autowired JdbcTemplate jdbc;

  @BeforeEach
  void seed() {
    jdbc.update("DELETE FROM relationship_block");
    jdbc.update("DELETE FROM engagement_reaction");
    jdbc.update("DELETE FROM content_animal_community");
    jdbc.update("DELETE FROM publication");
    jdbc.update(
        "INSERT INTO member_account (id, email, nickname) SELECT md5('liker' || i)::uuid, "
            + "'liker' || i || '@townpet.local', 'liker' || i FROM generate_series(1, ?) i "
            + "ON CONFLICT DO NOTHING",
        LIKERS);
    // 60 posts sharing timestamps in threes (id breaks the tie), with 0 to 30 likes each.
    jdbc.update(
        "INSERT INTO publication (id, author_member_id, type, title, body, lifecycle, created_at, "
            + "updated_at, version) SELECT md5('post' || i)::uuid, "
            + "CASE WHEN i % 4 = 0 THEN ?::uuid ELSE ?::uuid END, "
            + "CASE WHEN i % 3 = 0 THEN 'QA_QUESTION' ELSE 'FREE_BOARD' END, 'post ' || i, "
            + "CASE WHEN i % 2 = 0 THEN 'walk' ELSE 'food' END, "
            + "CASE WHEN i % 7 = 0 THEN 'DELETED' ELSE 'ACTIVE' END, t, t, 0 "
            + "FROM generate_series(1, 60) i, "
            + "LATERAL (SELECT timestamptz '2026-08-10 00:00Z' + (i / 3) * interval '1 hour' t) x",
        BLOCKED,
        VIEWER);
    jdbc.update(
        "INSERT INTO content_animal_community (content_kind, content_id, animal_code) "
            + "SELECT 'PUBLICATION', md5('post' || i)::uuid, 'DOG' "
            + "FROM generate_series(1, 60) i WHERE i % 5 <> 0");
    jdbc.update(
        "INSERT INTO engagement_reaction (id, publication_id, author_member_id, type, created_at) "
            + "SELECT gen_random_uuid(), md5('post' || i)::uuid, md5('liker' || k)::uuid, 'LIKE', "
            + "now() FROM generate_series(1, 60) i, LATERAL generate_series(1, (i * 7) % 31) k");
  }

  @Test
  void everyPageMatchesAFullRecount() throws Exception {
    assertListsMatchRecount(null);
    assertThat(pages("/api/v1/discovery/popular", null, 3)).isNotEmpty();
  }

  @Test
  void aModeratorSetsTheThresholdOfOneBoardWithoutChangingTheOthers() throws Exception {
    Cookie moderator =
        MfaTestSupport.completeEnrollment(mockMvc, login("demo-moderator@townpet.local"));
    try {
      change(moderator, "{\"DOG\":5}").andExpect(status().isOk());
      assertThat(pages("/api/v1/communities/dog/feed?sort=POPULAR", null, 50))
          .isEqualTo(recount(5, DOG))
          .isNotEqualTo(recount(20, DOG));
      assertThat(pages("/api/v1/discovery/popular", null, 50)).isEqualTo(recount(20, ""));
      assertThat(pages("/api/v1/communities/all/feed?sort=POPULAR", null, 50))
          .isEqualTo(recount(20, ""));

      change(moderator, "{\"ALL\":10}")
          .andExpect(jsonPath("$.items[0].board").value("ALL"))
          .andExpect(jsonPath("$.items[0].minLikes").value(10))
          .andExpect(jsonPath("$.items[1].board").value("DOG"))
          .andExpect(jsonPath("$.items[1].minLikes").value(5));
      assertThat(pages("/api/v1/discovery/popular", null, 50)).isEqualTo(recount(10, ""));

      for (String wrong :
          List.of("{\"DOG\":0}", "{\"DOG\":1001}", "{\"DOG\":null}", "{\"CAR\":3}")) {
        change(moderator, wrong).andExpect(status().isBadRequest());
      }
      assertThat(
              jdbc.queryForList(
                  "SELECT reason FROM moderation_action WHERE target_type = 'POPULAR_THRESHOLD'"
                      + " ORDER BY created_at",
                  String.class))
          .containsExactly("강아지 추천 20개 → 5개", "전체 추천 20개 → 10개");
    } finally {
      change(moderator, "{\"DOG\":20,\"ALL\":20}").andExpect(status().isOk());
    }
  }

  private ResultActions change(Cookie moderator, String minLikes) throws Exception {
    return mockMvc.perform(
        patch("/api/admin/popular-thresholds")
            .cookie(moderator)
            .with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"minLikes\":" + minLikes + "}"));
  }

  @Test
  void blockedAuthorsStayHiddenInCommunityLists() throws Exception {
    jdbc.update(
        "INSERT INTO relationship_block (id, blocker_member_id, blocked_member_id, created_at) "
            + "VALUES (gen_random_uuid(), ?, ?, now())",
        VIEWER,
        BLOCKED);
    assertListsMatchRecount(login());
  }

  @Test
  void unlikingBelowTheThresholdRemovesThePostAndLikingAgainRestoresIt() throws Exception {
    Cookie viewer = login();
    UUID post = postId(1);
    jdbc.update("DELETE FROM engagement_reaction WHERE publication_id = ?", post);
    like(post, 1, 19);
    assertThat(pages("/api/v1/discovery/popular", null, 50)).noneMatch(i -> i.startsWith(post + ""));
    react(post, viewer, true);
    assertThat(pages("/api/v1/discovery/popular", null, 50)).contains(post + ":20");
    react(post, viewer, true);
    assertThat(likeCount(post)).isEqualTo(20);
    react(post, viewer, false);
    assertThat(pages("/api/v1/discovery/popular", null, 50)).noneMatch(i -> i.startsWith(post + ""));
    react(post, viewer, false);
    assertThat(likeCount(post)).isEqualTo(19);
  }

  @Test
  void aShortPopularListIsToppedUpWithTheNewestPostsThatDrewAnswers() throws Exception {
    jdbc.update("DELETE FROM engagement_reaction WHERE type = 'LIKE'");
    like(postId(1), 1, 20);
    like(postId(59), 1, 3);
    like(postId(58), 1, 5);

    assertThat(pages("/api/v1/discovery/popular", null, 10)).containsExactly(postId(1) + ":20");
    assertThat(pages("/api/v1/discovery/popular?fill=true", null, 10))
        .containsExactly(postId(1) + ":20", postId(58) + ":5", postId(59) + ":3");
    assertThat(pages("/api/v1/discovery?type=QA_QUESTION,FREE_BOARD", null, 50)).hasSize(52);
  }

  @Test
  void concurrentLikesAndUnlikesOnOnePostAreAllCounted() throws Exception {
    UUID post = postId(31); // seeded without likes, so the first likes also race to create the row
    jdbc.update("DELETE FROM engagement_reaction WHERE publication_id = ?", post);
    jdbc.update("DELETE FROM engagement_like_count WHERE publication_id = ?", post);
    List<Callable<Void>> work = new ArrayList<>();
    for (int liker = 1; liker <= LIKERS; liker++) {
      int id = liker;
      work.add(
          () -> {
            for (int round = 0; round < 10; round++) {
              like(post, id, id);
              jdbc.update(
                  "DELETE FROM engagement_reaction WHERE publication_id = ? "
                      + "AND author_member_id = md5('liker' || ?)::uuid",
                  post,
                  id);
            }
            if (id % 2 == 0) like(post, id, id);
            return null;
          });
    }
    try (var threads = Executors.newFixedThreadPool(8)) {
      for (var result : threads.invokeAll(work)) result.get();
    }
    assertThat(likeCount(post)).isEqualTo(LIKERS / 2);
    assertCountersMatchRecount();
  }

  @Test
  void bulkSqlDateChangesAndPostDeletionKeepCountersInStep() throws Exception {
    jdbc.update("DELETE FROM engagement_reaction WHERE author_member_id = md5('liker1')::uuid");
    jdbc.update(
        "UPDATE publication SET created_at = created_at - interval '30 days' "
            + "WHERE type = 'QA_QUESTION'");
    assertListsMatchRecount(null);
    UUID post = postId(3);
    jdbc.update("DELETE FROM engagement_reaction WHERE publication_id = ?", post);
    jdbc.update("DELETE FROM publication WHERE id = ?", post);
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM engagement_like_count WHERE publication_id = ?",
                Integer.class,
                post))
        .isZero();
  }

  private void assertListsMatchRecount(@Nullable Cookie viewer) throws Exception {
    assertCountersMatchRecount();
    String hidden = viewer == null ? "" : " AND p.author_member_id <> '" + BLOCKED + "'";
    String dog = DOG;
    for (int limit : new int[] {1, 3, 50}) {
      assertThat(pages("/api/v1/discovery/popular", viewer, limit)).isEqualTo(recount(20, hidden));
      assertThat(pages("/api/v1/discovery/popular?query=WALK", viewer, limit))
          .isEqualTo(recount(20, hidden + " AND p.body = 'walk'"));
      assertThat(pages("/api/v1/communities/all/feed?sort=POPULAR", viewer, limit))
          .isEqualTo(recount(20, hidden));
      assertThat(pages("/api/v1/communities/dog/feed?sort=POPULAR", viewer, limit))
          .isEqualTo(recount(20, hidden + dog));
      assertThat(
              pages(
                  "/api/v1/communities/dog/feed?sort=POPULAR&board=questions"
                      + "&from=2026-08-10&to=2026-08-10",
                  viewer,
                  limit))
          .isEqualTo(
              recount(
                  20,
                  hidden
                      + dog
                      + " AND p.type = 'QA_QUESTION' AND p.created_at >= '2026-08-09 15:00Z'"
                      + " AND p.created_at < '2026-08-10 15:00Z'"));
    }
  }

  private List<String> recount(int threshold, String filter) {
    return jdbc.queryForList(
        "SELECT p.id || ':' || r.n FROM publication p JOIN "
            + RECOUNT
            + " ON r.publication_id = p.id WHERE p.lifecycle = 'ACTIVE' AND r.n >= "
            + threshold
            + filter
            + " ORDER BY p.created_at DESC, p.id DESC",
        String.class);
  }

  private void assertCountersMatchRecount() {
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM engagement_like_count l JOIN publication p "
                    + "ON p.id = l.publication_id LEFT JOIN "
                    + RECOUNT
                    + " ON r.publication_id = p.id WHERE l.like_count <> coalesce(r.n, 0) "
                    + "OR l.publication_created_at <> p.created_at",
                Integer.class))
        .isZero();
  }

  private List<String> pages(String path, @Nullable Cookie viewer, int limit) throws Exception {
    List<String> items = new ArrayList<>();
    String cursor = null;
    do {
      var request = get(path).queryParam("limit", String.valueOf(limit));
      if (viewer != null) request.cookie(viewer);
      if (cursor != null) request.queryParam("cursor", cursor);
      JsonNode body =
          new ObjectMapper()
              .readTree(
                  mockMvc
                      .perform(request)
                      .andExpect(status().isOk())
                      .andReturn()
                      .getResponse()
                      .getContentAsString());
      for (JsonNode item : body.path("items")) {
        items.add(item.path("id").asText() + ":" + item.path("recommendationCount").asLong());
      }
      assertThat(items).doesNotHaveDuplicates();
      JsonNode next = body.path("page").path("nextCursor");
      cursor = next.isNull() ? null : next.asText();
    } while (cursor != null);
    return items;
  }

  private void like(UUID post, int firstLiker, int lastLiker) {
    jdbc.update(
        "INSERT INTO engagement_reaction (id, publication_id, author_member_id, type, created_at) "
            + "SELECT gen_random_uuid(), ?, md5('liker' || k)::uuid, 'LIKE', now() "
            + "FROM generate_series(?, ?) k",
        post,
        firstLiker,
        lastLiker);
  }

  private void react(UUID post, Cookie member, boolean active) throws Exception {
    mockMvc
        .perform(
            put("/api/v1/publications/{id}/reaction", post)
                .cookie(member)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"active\":" + active + "}"))
        .andExpect(status().isOk());
  }

  private long likeCount(UUID post) {
    return Objects.requireNonNull(
        jdbc.queryForObject(
            "SELECT like_count FROM engagement_like_count WHERE publication_id = ?",
            Long.class,
            post));
  }

  private UUID postId(int number) {
    return Objects.requireNonNull(
        jdbc.queryForObject("SELECT md5('post' || ?)::uuid", UUID.class, number));
  }

  private Cookie login() throws Exception {
    return login("demo-member-1@townpet.local");
  }

  private Cookie login(String email) throws Exception {
    return Objects.requireNonNull(
        mockMvc
            .perform(
                post("/api/v1/auth/sessions")
                    .with(csrf())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(
                        "{\"email\":\"" + email + "\","
                            + "\"password\":\"townpet-demo-123!\"}"))
            .andExpect(status().isCreated())
            .andReturn()
            .getResponse()
            .getCookie("SESSION"));
  }
}
