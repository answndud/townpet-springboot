package com.townpet.engagement;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.townpet.support.PostgresSpringTest;
import com.townpet.support.RecordedStatements;
import jakarta.servlet.http.Cookie;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.lang.Nullable;
import org.springframework.test.web.servlet.MockMvc;

@PostgresSpringTest
class BookmarkedPublicationsTest {
  private static final String PATH = "/api/v1/members/me/bookmarks/publications";
  private static final UUID VIEWER = UUID.fromString("00000000-0000-4000-8000-000000000201");
  private static final UUID AUTHOR = UUID.fromString("00000000-0000-4000-8000-000000000202");
  private static final Instant START = Instant.parse("2026-01-01T00:00:00Z");

  @Autowired MockMvc mockMvc;
  @Autowired JdbcTemplate jdbc;
  private final ObjectMapper json = new ObjectMapper();

  @BeforeEach
  void resetState() {
    jdbc.update("DELETE FROM relationship_block");
    jdbc.update("DELETE FROM engagement_bookmark");
    jdbc.update("DELETE FROM content_animal_community");
    jdbc.update("DELETE FROM publication");
  }

  // Proven: caught saved posts without their author's nickname.
  @Test
  void returnsTheDetailShapeOrderedByLatestBookmark() throws Exception {
    UUID first = insertPublication(AUTHOR, 1);
    UUID second = insertPublication(AUTHOR, 2);
    UUID third = insertPublication(VIEWER, 3);
    jdbc.update(
        "INSERT INTO content_animal_community (content_kind, content_id, animal_code)"
            + " SELECT 'PUBLICATION', ?, code FROM animal_interest_option ORDER BY code LIMIT 2",
        second);
    // Bookmarked in a different order than written; the last two share a timestamp.
    bookmark(third, 1, 10);
    bookmark(first, 2, 20);
    bookmark(second, 3, 20);
    Cookie session = login();

    JsonNode saved = items(read(PATH, session));

    assertThat(ids(saved)).containsExactly(second, first, third);
    assertThat(saved.get(0).get("animalCommunityCodes")).hasSize(2);
    for (JsonNode item : saved) {
      assertThat(item)
          .isEqualTo(read("/api/v1/publications/" + item.get("id").asText(), session));
    }
  }

  @Test
  void leavesOutInactiveAndBlockedPostsButKeepsGuestPosts() throws Exception {
    UUID visible = insertPublication(VIEWER, 1);
    UUID deleted = insertPublication(AUTHOR, 2);
    UUID hidden = insertPublication(AUTHOR, 3);
    UUID blocked = insertPublication(AUTHOR, 4);
    UUID guest = insertPublication(null, 5);
    int position = 1;
    for (UUID id : List.of(visible, deleted, hidden, blocked, guest)) {
      bookmark(id, position, position++);
    }
    jdbc.update("UPDATE publication SET lifecycle = 'DELETED' WHERE id = ?", deleted);
    jdbc.update("UPDATE publication SET lifecycle = 'HIDDEN' WHERE id = ?", hidden);
    Cookie session = login();
    assertThat(ids(items(read(PATH, session)))).containsExactly(guest, blocked, visible);

    block(AUTHOR, VIEWER);
    assertThat(ids(items(read(PATH, session))))
        .as("a block by the author hides the post too")
        .containsExactly(guest, visible);

    jdbc.update("DELETE FROM relationship_block WHERE blocker_member_id = ?", AUTHOR);
    block(VIEWER, AUTHOR);
    JsonNode saved = items(read(PATH, session));
    assertThat(ids(saved)).containsExactly(guest, visible);
    assertThat(saved.get(0).get("authorId").isNull()).isTrue();
  }

  @Test
  void statementCountDoesNotGrowWithTheNumberOfBookmarksAndEveryOneIsReached() throws Exception {
    insertBookmarkedPublications(1, 2);
    Cookie session = login();
    read(PATH, session);
    List<String> few = statementsFor(session);

    insertBookmarkedPublications(3, 101);

    // Bookmarks, blocked authors, publications, animal tags and nicknames: one statement each.
    assertThat(few).hasSize(5);
    assertThat(statementsFor(session)).hasSameSizeAs(few);
    JsonNode first = read(PATH, session);
    assertThat(items(first)).hasSize(100);
    JsonNode rest = read(PATH + "?cursor=" + first.get("nextCursor").asText(), session);
    assertThat(ids(items(rest))).containsExactly(new UUID(0x4000L, 0x8000000000000001L));
    assertThat(rest.get("nextCursor").isNull()).isTrue();
    // The oldest bookmark is on the second page, and a search still finds it.
    assertThat(ids(items(read(PATH + "?query=Title 1&searchField=TITLE", session))))
        .contains(new UUID(0x4000L, 0x8000000000000001L));
    assertThat(items(read(PATH + "?query=title&searchField=BODY", session))).isEmpty();
  }

  @Test
  void returnsAnEmptyListWithoutBookmarks() throws Exception {
    assertThat(items(read(PATH, login()))).isEmpty();
  }

  /**
   * The statements of the endpoint itself. Spring Session is left out because it reads the session
   * once more when a response outgrows the output buffer, however many bookmarks there are.
   */
  private List<String> statementsFor(Cookie session) throws Exception {
    RecordedStatements.clear();
    read(PATH, session);
    return RecordedStatements.all().stream()
        .filter(sql -> !sql.contains("SPRING_SESSION"))
        .toList();
  }

  private void insertBookmarkedPublications(int from, int to) {
    for (int index = from; index <= to; index++) {
      bookmark(insertPublication(AUTHOR, index), index, index);
    }
  }

  private UUID insertPublication(@Nullable UUID authorId, int index) {
    UUID id = new UUID(0x4000L, 0x8000000000000000L + index);
    UUID guestId = null;
    if (authorId == null) {
      guestId = UUID.randomUUID();
      jdbc.update(
          "INSERT INTO guest_author (id, public_id, management_password_hash) VALUES (?, ?, 'x')",
          guestId,
          UUID.randomUUID());
    }
    OffsetDateTime at = START.plusSeconds(index).atOffset(ZoneOffset.UTC);
    jdbc.update(
        "INSERT INTO publication (id, author_member_id, guest_author_id, type, title, body,"
            + " lifecycle, created_at, updated_at, version)"
            + " VALUES (?, ?, ?, 'FREE_BOARD', ?, ?, 'ACTIVE', ?, ?, 0)",
        id,
        authorId,
        guestId,
        "title " + index,
        "body " + index,
        at,
        at);
    return id;
  }

  private void bookmark(UUID publicationId, int index, int secondsAfterStart) {
    jdbc.update(
        "INSERT INTO engagement_bookmark (id, publication_id, member_id, created_at)"
            + " VALUES (?, ?, ?, ?)",
        new UUID(0x5000L, 0x8000000000000000L + index),
        publicationId,
        VIEWER,
        START.plusSeconds(secondsAfterStart).atOffset(ZoneOffset.UTC));
  }

  private void block(UUID blockerId, UUID blockedId) {
    jdbc.update(
        "INSERT INTO relationship_block (id, blocker_member_id, blocked_member_id, created_at)"
            + " VALUES (?, ?, ?, CURRENT_TIMESTAMP)",
        UUID.randomUUID(),
        blockerId,
        blockedId);
  }

  private JsonNode read(String path, Cookie session) throws Exception {
    return json.readTree(
        mockMvc
            .perform(get(path).cookie(session))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsByteArray());
  }

  private static JsonNode items(JsonNode page) {
    return page.get("items");
  }

  private static List<UUID> ids(JsonNode items) {
    List<UUID> ids = new ArrayList<>();
    items.forEach(item -> ids.add(UUID.fromString(item.get("id").asText())));
    return ids;
  }

  private Cookie login() throws Exception {
    return Objects.requireNonNull(
        mockMvc
            .perform(
                post("/api/v1/auth/sessions")
                    .with(csrf())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(
                        "{\"email\":\"demo-member-1@townpet.local\",\"password\":\"townpet-demo-123!\"}"))
            .andExpect(status().isCreated())
            .andReturn()
            .getResponse()
            .getCookie("SESSION"));
  }
}
