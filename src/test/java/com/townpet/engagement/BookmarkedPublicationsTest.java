package com.townpet.engagement;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.townpet.support.PostgresTestContainer;
import jakarta.servlet.http.Cookie;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DelegatingDataSource;
import org.springframework.lang.Nullable;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@Tag("integration")
class BookmarkedPublicationsTest {
  private static final String PATH = "/api/v1/members/me/bookmarks/publications";
  private static final UUID VIEWER = UUID.fromString("00000000-0000-4000-8000-000000000201");
  private static final UUID AUTHOR = UUID.fromString("00000000-0000-4000-8000-000000000202");
  private static final Instant START = Instant.parse("2026-01-01T00:00:00Z");

  @DynamicPropertySource
  static void databaseProperties(DynamicPropertyRegistry registry) {
    PostgresTestContainer.register(registry);
  }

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

    JsonNode saved = read(PATH, session);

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
    assertThat(ids(read(PATH, session))).containsExactly(guest, blocked, visible);

    block(AUTHOR, VIEWER);
    assertThat(ids(read(PATH, session)))
        .as("a block by the author hides the post too")
        .containsExactly(guest, visible);

    jdbc.update("DELETE FROM relationship_block WHERE blocker_member_id = ?", AUTHOR);
    block(VIEWER, AUTHOR);
    JsonNode saved = read(PATH, session);
    assertThat(ids(saved)).containsExactly(guest, visible);
    assertThat(saved.get(0).get("authorId").isNull()).isTrue();
  }

  @Test
  void statementCountDoesNotGrowWithTheNumberOfBookmarksAndTheListIsCapped() throws Exception {
    insertBookmarkedPublications(1, 2);
    Cookie session = login();
    read(PATH, session);
    List<String> few = statementsFor(session);

    insertBookmarkedPublications(3, 101);

    // Bookmarks, blocked authors, publications, animal tags and nicknames: one statement each.
    assertThat(few).hasSize(5);
    assertThat(statementsFor(session)).hasSameSizeAs(few);
    assertThat(read(PATH, session)).hasSize(100);
  }

  @Test
  void returnsAnEmptyListWithoutBookmarksAndRequiresSignIn() throws Exception {
    assertThat(read(PATH, login())).isEmpty();
    mockMvc.perform(get(PATH)).andExpect(status().isUnauthorized());
  }

  /**
   * The statements of the endpoint itself. Spring Session is left out because it reads the session
   * once more when a response outgrows the output buffer, however many bookmarks there are.
   */
  private List<String> statementsFor(Cookie session) throws Exception {
    StatementCounter.STATEMENTS.get().clear();
    read(PATH, session);
    return StatementCounter.STATEMENTS.get().stream()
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

  /** Records every prepared statement, whether it comes from Hibernate, jOOQ or JdbcTemplate. */
  @TestConfiguration
  static class StatementCounter {
    // MockMvc runs on the test thread, so background jobs stay out of the count.
    static final ThreadLocal<List<String>> STATEMENTS = ThreadLocal.withInitial(ArrayList::new);

    @Bean
    static BeanPostProcessor countingDataSource() {
      return new BeanPostProcessor() {
        @Override
        public Object postProcessAfterInitialization(Object bean, String beanName) {
          return bean instanceof DataSource source ? new CountingDataSource(source) : bean;
        }
      };
    }
  }

  private static final class CountingDataSource extends DelegatingDataSource {
    CountingDataSource(DataSource target) {
      super(target);
    }

    @Override
    public Connection getConnection() throws SQLException {
      Connection target = super.getConnection();
      return (Connection)
          Proxy.newProxyInstance(
              Connection.class.getClassLoader(),
              new Class<?>[] {Connection.class},
              (proxy, method, arguments) -> {
                if (method.getName().equals("prepareStatement")) {
                  StatementCounter.STATEMENTS.get().add((String) arguments[0]);
                }
                try {
                  return method.invoke(target, arguments);
                } catch (InvocationTargetException exception) {
                  throw exception.getCause();
                }
              });
    }
  }
}
