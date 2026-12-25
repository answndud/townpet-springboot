package com.townpet.engagement;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.townpet.support.PostgresTestContainer;
import jakarta.persistence.EntityManagerFactory;
import jakarta.servlet.http.Cookie;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

@SpringBootTest(properties = "spring.jpa.properties.hibernate.generate_statistics=true")
@AutoConfigureMockMvc
@ActiveProfiles("test")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@Tag("integration")
class PublicMemberActivityControllerTest {
  private static final UUID AUTHOR_ID = UUID.fromString("00000000-0000-4000-8000-000000000201");
  private static final UUID MEMBER_ID = UUID.fromString("00000000-0000-4000-8000-000000000202");
  private static final Instant BASE_TIME = Instant.parse("2026-01-01T00:00:00Z");

  @DynamicPropertySource
  static void databaseProperties(DynamicPropertyRegistry registry) {
    PostgresTestContainer.register(registry);
  }

  @Autowired MockMvc mockMvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired EntityManagerFactory entityManagerFactory;

  private Cookie viewer;

  @BeforeEach
  void resetState() throws Exception {
    jdbc.update("DELETE FROM engagement_comment");
    jdbc.update("DELETE FROM engagement_reaction");
    jdbc.update("DELETE FROM engagement_bookmark");
    jdbc.update("DELETE FROM relationship_block");
    jdbc.update("DELETE FROM publication");
    setVisibility(true);
    viewer = login();
  }

  @Test
  void aBlockInEitherDirectionHidesTheMembersPages() throws Exception {
    List<String> pages =
        List.of(
            "/api/v1/members/" + AUTHOR_ID + "/publications",
            "/api/v1/members/" + AUTHOR_ID + "/comments",
            "/api/v1/members/" + AUTHOR_ID + "/reactions",
            "/api/users/" + AUTHOR_ID + "/profile-summary");
    for (String page : pages) {
      mockMvc.perform(get(page).cookie(viewer)).andExpect(status().isOk());
    }

    UUID block = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO relationship_block (id, blocker_member_id, blocked_member_id, created_at)"
            + " VALUES (?, ?, ?, CURRENT_TIMESTAMP)",
        block,
        AUTHOR_ID,
        MEMBER_ID);
    for (String page : pages) {
      mockMvc.perform(get(page).cookie(viewer)).andExpect(status().isNotFound());
    }
    mockMvc.perform(get(pages.getLast())).andExpect(status().isOk());

    jdbc.update(
        "UPDATE relationship_block SET blocker_member_id = blocked_member_id,"
            + " blocked_member_id = blocker_member_id WHERE id = ?",
        block);
    for (String page : pages) {
      mockMvc.perform(get(page).cookie(viewer)).andExpect(status().isNotFound());
    }
  }

  @Test
  void commentsAreNewestFirstWithoutThoseOnInactivePublications() throws Exception {
    insertPublication(1, "ACTIVE");
    insertPublication(2, "DELETED");
    insertPublication(3, "ACTIVE");
    insertComment(1, 1);
    insertComment(2, 2);
    insertComment(3, 3);
    insertComment(4, 1);

    mockMvc
        .perform(get("/api/v1/members/{id}/comments", MEMBER_ID).cookie(viewer))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[*].body", contains("comment 4", "comment 3", "comment 1")))
        .andExpect(
            jsonPath(
                "$[*].publicationId",
                contains(
                    publicationId(1).toString(),
                    publicationId(3).toString(),
                    publicationId(1).toString())));
  }

  @Test
  void reactionsAreNewestFirstWithoutThoseOnInactivePublications() throws Exception {
    insertPublication(1, "ACTIVE");
    insertPublication(2, "DELETED");
    insertPublication(3, "ACTIVE");
    insertReaction(1);
    insertReaction(2);
    insertReaction(3);

    mockMvc
        .perform(get("/api/v1/members/{id}/reactions", MEMBER_ID).cookie(viewer))
        .andExpect(status().isOk())
        .andExpect(
            jsonPath(
                "$[*].publicationId",
                contains(publicationId(3).toString(), publicationId(1).toString())))
        .andExpect(jsonPath("$[0].type").value("LIKE"));
  }

  @ParameterizedTest
  @ValueSource(strings = {"comments", "reactions"})
  void filteredRowsAreNotReplacedByOlderOnes(String activity) throws Exception {
    insertActivity(1, 100);
    insertPublication(101, "DELETED");
    insertComment(101, 101);
    insertReaction(101);

    mockMvc
        .perform(get("/api/v1/members/{id}/{activity}", MEMBER_ID, activity).cookie(viewer))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$", hasSize(99)))
        .andExpect(jsonPath("$[0].publicationId").value(publicationId(100).toString()))
        .andExpect(jsonPath("$[98].publicationId").value(publicationId(2).toString()));
  }

  @ParameterizedTest
  @ValueSource(strings = {"comments", "reactions"})
  void hiddenActivityIsEmpty(String activity) throws Exception {
    insertActivity(1, 1);
    setVisibility(false);

    mockMvc
        .perform(get("/api/v1/members/{id}/{activity}", MEMBER_ID, activity).cookie(viewer))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$", hasSize(0)));
  }

  @ParameterizedTest
  @ValueSource(strings = {"comments", "reactions"})
  void unknownMemberIsNotFound(String activity) throws Exception {
    mockMvc
        .perform(get("/api/v1/members/{id}/{activity}", UUID.randomUUID(), activity).cookie(viewer))
        .andExpect(status().isNotFound());
  }

  @ParameterizedTest
  @ValueSource(strings = {"comments", "reactions"})
  void queryCountDoesNotGrowWithTheNumberOfRows(String activity) throws Exception {
    long empty = countStatements(activity, 0);
    insertActivity(1, 1);
    long one = countStatements(activity, 1);
    insertActivity(2, 100);
    long hundred = countStatements(activity, 100);

    assertThat(one).isEqualTo(empty + 1);
    assertThat(hundred).isEqualTo(one);
  }

  private Cookie login() throws Exception {
    MvcResult result =
        mockMvc
            .perform(
                post("/api/v1/auth/sessions")
                    .with(csrf())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(
                        "{\"email\":\"demo-member-2@townpet.local\",\"password\":\"townpet-demo-123!\"}"))
            .andExpect(status().isCreated())
            .andReturn();
    return Objects.requireNonNull(result.getResponse().getCookie("SESSION"));
  }

  private long countStatements(String activity, int expectedRows) throws Exception {
    Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
    statistics.clear();
    mockMvc
        .perform(get("/api/v1/members/{id}/{activity}", MEMBER_ID, activity).cookie(viewer))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$", hasSize(expectedRows)));
    return statistics.getPrepareStatementCount();
  }

  private void insertActivity(int from, int to) {
    for (int i = from; i <= to; i++) {
      insertPublication(i, "ACTIVE");
      insertComment(i, i);
      insertReaction(i);
    }
  }

  private void setVisibility(boolean visible) {
    jdbc.update("DELETE FROM member_profile WHERE member_id = ?", MEMBER_ID);
    jdbc.update(
        "INSERT INTO member_profile (member_id, bio, show_public_comments, show_public_reactions, updated_at) "
            + "VALUES (?, '', ?, ?, CURRENT_TIMESTAMP)",
        MEMBER_ID,
        visible,
        visible);
  }

  private void insertPublication(int number, String lifecycle) {
    jdbc.update(
        "INSERT INTO publication (id, author_member_id, type, title, body, lifecycle, created_at, updated_at, version) "
            + "VALUES (?, ?, 'FREE_BOARD', 'title', 'body', ?, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0)",
        publicationId(number),
        AUTHOR_ID,
        lifecycle);
  }

  private void insertComment(int number, int publicationNumber) {
    jdbc.update(
        "INSERT INTO engagement_comment (id, publication_id, author_member_id, body, lifecycle, created_at, updated_at) "
            + "VALUES (?, ?, ?, ?, 'ACTIVE', ?, ?)",
        UUID.randomUUID(),
        publicationId(publicationNumber),
        MEMBER_ID,
        "comment " + number,
        createdAt(number),
        createdAt(number));
  }

  private void insertReaction(int publicationNumber) {
    jdbc.update(
        "INSERT INTO engagement_reaction (id, publication_id, author_member_id, type, created_at) "
            + "VALUES (?, ?, ?, 'LIKE', ?)",
        UUID.randomUUID(),
        publicationId(publicationNumber),
        MEMBER_ID,
        createdAt(publicationNumber));
  }

  private static UUID publicationId(int number) {
    return new UUID(0x4000L, 0x8000_0000_0000_0000L + number);
  }

  private static Timestamp createdAt(int number) {
    return Timestamp.from(BASE_TIME.plusSeconds(number));
  }
}
