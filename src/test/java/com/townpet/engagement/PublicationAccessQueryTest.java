package com.townpet.engagement;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.townpet.notification.api.NotificationEvent;
import com.townpet.support.PostgresTestContainer;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import org.hibernate.resource.jdbc.spi.StatementInspector;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.web.servlet.MockMvc;

/** Interactions check publication access with one narrow query and never load the body. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@RecordApplicationEvents
@Tag("integration")
class PublicationAccessQueryTest {
  private static final UUID AUTHOR = UUID.fromString("00000000-0000-4000-8000-000000000201");
  private static final UUID READER = UUID.fromString("00000000-0000-4000-8000-000000000202");
  private static final UUID MEMBER_POST = UUID.fromString("00000000-0000-4000-8000-000000000511");
  private static final UUID GUEST_POST = UUID.fromString("00000000-0000-4000-8000-000000000512");
  private static final UUID HIDDEN_POST = UUID.fromString("00000000-0000-4000-8000-000000000513");
  private static final UUID GUEST = UUID.fromString("00000000-0000-4000-8000-000000000611");

  @DynamicPropertySource
  static void databaseProperties(DynamicPropertyRegistry registry) {
    PostgresTestContainer.register(registry);
    registry.add(
        "spring.jpa.properties.hibernate.session_factory.statement_inspector",
        PublicationSelects.class::getName);
  }

  @Autowired MockMvc mockMvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired CommentService comments;
  @Autowired ReactionService reactions;
  @Autowired BookmarkService bookmarks;
  @Autowired ApplicationEvents events;

  @BeforeEach
  void resetState() {
    jdbc.update("DELETE FROM engagement_comment");
    jdbc.update("DELETE FROM engagement_reaction");
    jdbc.update("DELETE FROM engagement_bookmark");
    jdbc.update("DELETE FROM relationship_block");
    jdbc.update("DELETE FROM publication_metric");
    jdbc.update("DELETE FROM publication");
    jdbc.update(
        "INSERT INTO guest_author (id, public_id, management_password_hash, created_at)"
            + " VALUES (?, ?, 'unused', CURRENT_TIMESTAMP) ON CONFLICT (id) DO NOTHING",
        GUEST,
        UUID.randomUUID());
    insertPublication(MEMBER_POST, AUTHOR, null, "ACTIVE");
    insertPublication(GUEST_POST, null, GUEST, "ACTIVE");
    insertPublication(HIDDEN_POST, AUTHOR, null, "HIDDEN");
    PublicationSelects.SQL.clear();
  }

  @Test
  void memberCommentLooksUpThePublicationOnceAndNotifiesItsAuthor() {
    comments.create(READER, MEMBER_POST, null, "댓글");

    assertOneNarrowPublicationSelect();
    assertThat(notifiedMembers()).containsExactly(AUTHOR);
  }

  @Test
  void guestCommentLooksUpThePublicationOnceAndNotifiesItsAuthor() {
    comments.createGuest("guest-password", MEMBER_POST, null, "비회원 댓글");

    assertOneNarrowPublicationSelect();
    assertThat(notifiedMembers()).containsExactly(AUTHOR);
  }

  @Test
  void newLikeLooksUpThePublicationOnceAndNotifiesItsAuthor() {
    reactions.set(READER, MEMBER_POST, true);

    assertOneNarrowPublicationSelect();
    assertThat(notifiedMembers()).containsExactly(AUTHOR);
  }

  @Test
  void bookmarkLooksUpThePublicationOnce() {
    bookmarks.set(READER, MEMBER_POST, true);

    assertOneNarrowPublicationSelect();
  }

  @Test
  void guestPostsAcceptInteractionsWithoutNotifyingAnyone() {
    comments.create(READER, GUEST_POST, null, "댓글");
    comments.createGuest("guest-password", GUEST_POST, null, "비회원 댓글");
    assertThat(reactions.set(READER, GUEST_POST, true).count()).isEqualTo(1);
    assertThat(bookmarks.set(READER, GUEST_POST, true).active()).isTrue();

    assertThat(notifiedMembers()).isEmpty();
  }

  @Test
  void hiddenPostsKeepEachInteractionsOwnNotFoundProblem() {
    assertThatThrownBy(() -> comments.create(READER, HIDDEN_POST, null, "댓글"))
        .isInstanceOf(CommentPublicationNotFoundException.class);
    assertThatThrownBy(() -> reactions.set(READER, HIDDEN_POST, true))
        .isInstanceOf(ReactionPublicationNotFoundException.class);
    assertThatThrownBy(() -> bookmarks.set(READER, HIDDEN_POST, true))
        .isInstanceOf(BookmarkPublicationNotFoundException.class);
  }

  @Test
  void blockedAuthorsKeepEachInteractionsOwnNotFoundProblem() {
    jdbc.update(
        "INSERT INTO relationship_block (id, blocker_member_id, blocked_member_id, created_at)"
            + " VALUES (?, ?, ?, CURRENT_TIMESTAMP)",
        UUID.randomUUID(),
        READER,
        AUTHOR);

    assertThatThrownBy(() -> comments.create(READER, MEMBER_POST, null, "댓글"))
        .isInstanceOf(CommentPublicationNotFoundException.class);
    assertThatThrownBy(() -> reactions.set(READER, MEMBER_POST, true))
        .isInstanceOf(ReactionPublicationNotFoundException.class);
    assertThatThrownBy(() -> bookmarks.set(READER, MEMBER_POST, true))
        .isInstanceOf(BookmarkPublicationNotFoundException.class);
  }

  @Test
  void postMetricsCheckVisibilityWithoutLoadingTheBody() throws Exception {
    mockMvc.perform(get("/api/posts/{id}/stats", MEMBER_POST)).andExpect(status().isOk());
    assertOneNarrowPublicationSelect();

    mockMvc
        .perform(post("/api/posts/{id}/view", GUEST_POST).with(csrf()))
        .andExpect(status().isOk());
    mockMvc
        .perform(post("/api/posts/{id}/share", GUEST_POST).with(csrf()))
        .andExpect(status().isOk());

    mockMvc.perform(get("/api/posts/{id}/stats", HIDDEN_POST)).andExpect(status().isNotFound());
    mockMvc
        .perform(post("/api/posts/{id}/view", HIDDEN_POST).with(csrf()))
        .andExpect(status().isNotFound());
    mockMvc
        .perform(post("/api/posts/{id}/share", HIDDEN_POST).with(csrf()))
        .andExpect(status().isNotFound());
  }

  private void insertPublication(UUID id, UUID memberId, UUID guestId, String lifecycle) {
    jdbc.update(
        "INSERT INTO publication (id, author_member_id, guest_author_id, type, title, body,"
            + " lifecycle, created_at, updated_at, version) VALUES (?, ?, ?, 'FREE_BOARD', '제목',"
            + " '본문', ?, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0)",
        id,
        memberId,
        guestId,
        lifecycle);
  }

  private List<UUID> notifiedMembers() {
    return events.stream(NotificationEvent.class).map(NotificationEvent::recipientMemberId).toList();
  }

  private static void assertOneNarrowPublicationSelect() {
    assertThat(PublicationSelects.SQL)
        .singleElement()
        .asString()
        .doesNotContain(".body")
        .doesNotContain(".title");
  }

  /** Records the Hibernate selects that read the publication table. */
  public static final class PublicationSelects implements StatementInspector {
    static final List<String> SQL = new CopyOnWriteArrayList<>();

    @Override
    public String inspect(String sql) {
      if (sql.startsWith("select") && sql.contains(" from publication ")) SQL.add(sql);
      return sql;
    }
  }
}
