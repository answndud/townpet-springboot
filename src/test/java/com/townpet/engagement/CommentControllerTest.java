package com.townpet.engagement;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.townpet.support.PostgresSpringTest;
import com.townpet.support.SentNotifications;
import jakarta.servlet.http.Cookie;
import com.townpet.identity.MfaTestSupport;
import java.util.Objects;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

@PostgresSpringTest
class CommentControllerTest {
  private static final UUID MEMBER_ID = UUID.fromString("00000000-0000-4000-8000-000000000201");
  private static final UUID NEIGHBORHOOD_ID =
      UUID.fromString("00000000-0000-4000-8000-000000000101");

  @Autowired MockMvc mockMvc;
  @Autowired JdbcTemplate jdbc;

  @BeforeEach
  void resetState() {
    jdbc.update("DELETE FROM relationship_block");
    jdbc.update("DELETE FROM engagement_comment");
    jdbc.update("DELETE FROM engagement_reaction");
    jdbc.update("DELETE FROM engagement_bookmark");
    jdbc.update("DELETE FROM publication");
    jdbc.update("DELETE FROM member_profile WHERE member_id = ?", MEMBER_ID);
    jdbc.update(
        "INSERT INTO member_profile (member_id, bio, neighborhood_id, updated_at) "
            + "VALUES (?, '', ?, CURRENT_TIMESTAMP)",
        MEMBER_ID,
        NEIGHBORHOOD_ID);
  }

  @Test
  void membersCreateStableCommentsAndOnlyAuthorsCanDelete() throws Exception {
    String publicationId = createPublication(login("demo-member-1@townpet.local"));
    CookiePair actors =
        new CookiePair(login("demo-member-1@townpet.local"), login("demo-member-2@townpet.local"));

    mockMvc
        .perform(get("/api/v1/publications/{publicationId}/comments", publicationId))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items.length()").value(0));
    mockMvc
        .perform(
            post("/api/v1/publications/{publicationId}/comments", publicationId)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"body\":\"비회원 댓글은 막혀야 합니다.\"}"))
        .andExpect(status().isUnauthorized());

    String firstCommentId = createComment(publicationId, actors.author(), "첫 번째 댓글");
    String secondCommentId = createComment(publicationId, actors.other(), "두 번째 댓글");

    mockMvc
        .perform(get("/api/v1/publications/{publicationId}/comments", publicationId))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items.length()").value(2))
        .andExpect(jsonPath("$.items[0].id").value(firstCommentId))
        .andExpect(jsonPath("$.items[0].body").value("첫 번째 댓글"))
        .andExpect(jsonPath("$.items[0].authorType").value("MEMBER"))
        .andExpect(jsonPath("$.items[1].id").value(secondCommentId));

    mockMvc
        .perform(
            delete(
                    "/api/v1/publications/{publicationId}/comments/{commentId}",
                    publicationId,
                    firstCommentId)
                .cookie(actors.other())
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"version\":0}"))
        .andExpect(status().isForbidden());

    jdbc.update(
        "UPDATE engagement_comment SET version = 1 WHERE id = ?", UUID.fromString(firstCommentId));
    mockMvc
        .perform(
            delete(
                    "/api/v1/publications/{publicationId}/comments/{commentId}",
                    publicationId,
                    firstCommentId)
                .cookie(actors.author())
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"version\":0}"))
        .andExpect(status().isConflict());
    mockMvc
        .perform(
            delete(
                    "/api/v1/publications/{publicationId}/comments/{commentId}",
                    publicationId,
                    firstCommentId)
                .cookie(actors.author())
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"version\":1}"))
        .andExpect(status().isNoContent());
    org.assertj.core.api.Assertions.assertThat(
            jdbc.queryForObject(
                "SELECT lifecycle FROM engagement_comment WHERE id = ?",
                String.class,
                UUID.fromString(firstCommentId)))
        .isEqualTo("DELETED");
    mockMvc
        .perform(get("/api/v1/publications/{publicationId}/comments", publicationId))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items.length()").value(1))
        .andExpect(jsonPath("$.items[0].id").value(secondCommentId));

    String otherPublicationId = createPublication(actors.author());
    mockMvc
        .perform(
            delete(
                    "/api/v1/publications/{publicationId}/comments/{commentId}",
                    otherPublicationId,
                    secondCommentId)
                .cookie(actors.other())
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"version\":0}"))
        .andExpect(status().isNotFound());

    mockMvc
        .perform(
            delete("/api/v1/publications/{publicationId}", publicationId)
                .cookie(actors.author())
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"version\":0}"))
        .andExpect(status().isNoContent());
    mockMvc
        .perform(
            post("/api/v1/publications/{publicationId}/comments", publicationId)
                .cookie(actors.author())
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"body\":\"삭제된 글에는 쓸 수 없습니다.\"}"))
        .andExpect(status().isNotFound());
    mockMvc
        .perform(get("/api/v1/publications/{publicationId}/comments", publicationId))
        .andExpect(status().isNotFound());
  }

  @Test
  void guestsCanCommentOnPublicationsAndRepliesStayOneLevelDeep() throws Exception {
    String publicationId = createPublication(login("demo-member-1@townpet.local"));
    MvcResult rootResult =
        mockMvc
            .perform(
                post("/api/guest/posts/{publicationId}/comments", publicationId)
                    .with(csrf())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"password\":\"guest-password\",\"body\":\"비회원 댓글\"}"))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.authorType").value("GUEST"))
            .andReturn();
    org.assertj.core.api.Assertions.assertThat(
            rootResult.getResponse().getCookie("TOWNPET_GUEST_ID"))
        .isNull();
    String rootId =
        new com.fasterxml.jackson.databind.ObjectMapper()
            .readTree(rootResult.getResponse().getContentAsString())
            .path("id")
            .asText();

    MvcResult replyResult =
        mockMvc
            .perform(
                post("/api/guest/posts/{publicationId}/comments", publicationId)
                    .with(csrf())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(
                        "{\"password\":\"guest-password\",\"body\":\"비회원 답글\","
                            + "\"parentCommentId\":\""
                            + rootId
                            + "\"}"))
            .andExpect(status().isCreated())
            .andReturn();
    String replyId =
        new com.fasterxml.jackson.databind.ObjectMapper()
            .readTree(replyResult.getResponse().getContentAsString())
            .path("id")
            .asText();

    mockMvc
        .perform(
            post("/api/guest/posts/{publicationId}/comments", publicationId)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "{\"password\":\"guest-password\",\"body\":\"깊은 답글\","
                        + "\"parentCommentId\":\""
                        + replyId
                        + "\"}"))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.parentCommentId").value(rootId));

    mockMvc
        .perform(get("/api/v1/publications/{publicationId}/comments", publicationId))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items.length()").value(3))
        .andExpect(jsonPath("$.items[0].authorType").value("GUEST"))
        .andExpect(jsonPath("$.items[0].authorId").isEmpty());
    for (int attempt = 0; attempt < 5; attempt++) {
      mockMvc
          .perform(
              org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch(
                      "/api/guest/posts/{publicationId}/comments/{commentId}", publicationId, rootId)
                  .with(csrf())
                  .contentType(MediaType.APPLICATION_JSON)
                  .content("{\"password\":\"wrong-password\",\"version\":0,\"body\":\"변경 시도\"}"))
          .andExpect(status().isUnauthorized());
    }
    mockMvc
        .perform(
            org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch(
                    "/api/guest/posts/{publicationId}/comments/{commentId}", publicationId, rootId)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"password\":\"guest-password\",\"version\":0,\"body\":\"수정한 댓글\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.body").value("수정한 댓글"));
    mockMvc
        .perform(
            delete("/api/guest/posts/{publicationId}/comments/{commentId}", publicationId, rootId)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"password\":\"guest-password\",\"version\":1}"))
        .andExpect(status().isNoContent());
  }

  @Test
  void moderatorCanFindUnreportedGuestCommentsDeleteAndRestoreWithAudit() throws Exception {
    String publicationId = createPublication(login("demo-member-1@townpet.local"));
    MvcResult commentResult =
        mockMvc
            .perform(
                post("/api/guest/posts/{publicationId}/comments", publicationId)
                    .with(csrf())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"password\":\"guest-password\",\"body\":\"신고하지 않은 댓글\"}"))
            .andExpect(status().isCreated())
            .andReturn();
    String commentId =
        new com.fasterxml.jackson.databind.ObjectMapper()
            .readTree(commentResult.getResponse().getContentAsString())
            .path("id")
            .asText();
    org.assertj.core.api.Assertions.assertThat(
            jdbc.queryForObject(
                "SELECT COUNT(*) FROM trust_report WHERE target_type = 'COMMENT' AND target_id = ?",
                Integer.class,
                UUID.fromString(commentId)))
        .isZero();

    Cookie moderator = MfaTestSupport.completeEnrollment(mockMvc, login("demo-moderator@townpet.local"));

    mockMvc
        .perform(get("/api/admin/comments").param("authorType", "GUEST").cookie(moderator))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].id").value(commentId))
        .andExpect(jsonPath("$[0].lifecycle").value("ACTIVE"));

    mockMvc
        .perform(
            post("/api/admin/comments/{commentId}/moderation", commentId)
                .cookie(moderator)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"action\":\"DELETE\",\"reason\":\"운영 기준 위반\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.lifecycle").value("MODERATOR_DELETED"));
    mockMvc
        .perform(get("/api/v1/publications/{publicationId}/comments", publicationId))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items.length()").value(0));

    mockMvc
        .perform(
            post("/api/admin/comments/{commentId}/moderation", commentId)
                .cookie(moderator)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"action\":\"RESTORE\",\"reason\":\"재검토 결과 복구\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.lifecycle").value("ACTIVE"));
    mockMvc
        .perform(get("/api/v1/publications/{publicationId}/comments", publicationId))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items.length()").value(1));
    // Readers see an edited mark when these differ, and only the author can edit.
    org.assertj.core.api.Assertions.assertThat(
            jdbc.queryForObject(
                "SELECT updated_at = created_at FROM engagement_comment WHERE id = ?",
                Boolean.class,
                UUID.fromString(commentId)))
        .isTrue();
    org.assertj.core.api.Assertions.assertThat(
            jdbc.queryForList(
                "SELECT action FROM moderation_action WHERE target_type = 'COMMENT' AND target_id = ? ORDER BY created_at",
                String.class,
                UUID.fromString(commentId)))
        .containsExactly("COMMENT_DELETED", "COMMENT_RESTORED");
  }

  @Test
  void commentsArePagedOldestFirstWithoutGapsOrDuplicates() throws Exception {
    Cookie author = login("demo-member-1@townpet.local");
    String publicationId = createPublication(author);
    java.util.List<String> expected = new java.util.ArrayList<>();
    for (int index = 1; index <= 5; index++) {
      createComment(publicationId, author, "댓글 " + index);
      expected.add("댓글 " + index);
    }

    java.util.List<String> bodies = new java.util.ArrayList<>();
    java.util.List<Integer> pageSizes = new java.util.ArrayList<>();
    String cursor = null;
    do {
      var request =
          get("/api/v1/publications/{publicationId}/comments", publicationId).param("limit", "2");
      if (cursor != null) request.param("cursor", cursor);
      var body =
          new com.fasterxml.jackson.databind.ObjectMapper()
              .readTree(
                  mockMvc
                      .perform(request)
                      .andExpect(status().isOk())
                      .andReturn()
                      .getResponse()
                      .getContentAsString());
      pageSizes.add(body.path("items").size());
      body.path("items").forEach(item -> bodies.add(item.path("body").asText()));
      cursor = body.path("nextCursor").isNull() ? null : body.path("nextCursor").asText();
    } while (cursor != null);

    org.assertj.core.api.Assertions.assertThat(bodies).containsExactlyElementsOf(expected);
    org.assertj.core.api.Assertions.assertThat(pageSizes).containsExactly(2, 2, 1);
    // Without a limit the first page holds everything and there is no next page.
    mockMvc
        .perform(get("/api/v1/publications/{publicationId}/comments", publicationId))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items.length()").value(5))
        .andExpect(jsonPath("$.nextCursor").isEmpty());
  }

  @Test
  void commentListRejectsABadCursorOrPageSize() throws Exception {
    String publicationId = createPublication(login("demo-member-1@townpet.local"));
    mockMvc
        .perform(
            get("/api/v1/publications/{publicationId}/comments", publicationId)
                .param("cursor", "not-a-cursor"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_PAGE_REQUEST"));
    mockMvc
        .perform(
            get("/api/v1/publications/{publicationId}/comments", publicationId)
                .param("limit", "0"))
        .andExpect(status().isBadRequest());
    mockMvc
        .perform(
            get("/api/v1/publications/{publicationId}/comments", publicationId)
                .param("limit", "501"))
        .andExpect(status().isBadRequest());
  }

  @Test
  void commentEditRequiresTheCommentToBelongToThePathPublication() throws Exception {
    Cookie author = login("demo-member-1@townpet.local");
    String publicationId = createPublication(author);
    String otherPublicationId = createPublication(author);
    Cookie commenter = login("demo-member-2@townpet.local");
    String commentId = createComment(publicationId, commenter, "원래 댓글");

    mockMvc
        .perform(
            patch(
                    "/api/v1/publications/{publicationId}/comments/{commentId}",
                    otherPublicationId,
                    commentId)
                .cookie(commenter)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"version\":0,\"body\":\"다른 게시글 경로로 수정\"}"))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("COMMENT_NOT_FOUND"))
        .andExpect(jsonPath("$.traceId").isNotEmpty());
    mockMvc
        .perform(get("/api/v1/publications/{publicationId}/comments", publicationId))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items[0].body").value("원래 댓글"));
    mockMvc
        .perform(
            patch(
                    "/api/v1/publications/{publicationId}/comments/{commentId}",
                    publicationId,
                    commentId)
                .cookie(commenter)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"version\":0,\"body\":\"올바른 경로로 수정\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.body").value("올바른 경로로 수정"));
  }

  @Test
  void membersCannotEditOrDeleteGuestComments() throws Exception {
    String publicationId = createPublication(login("demo-member-1@townpet.local"));
    MvcResult guestComment =
        mockMvc
            .perform(
                post("/api/guest/posts/{publicationId}/comments", publicationId)
                    .with(csrf())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"password\":\"guest-password\",\"body\":\"비회원 댓글\"}"))
            .andExpect(status().isCreated())
            .andReturn();
    String commentId =
        new com.fasterxml.jackson.databind.ObjectMapper()
            .readTree(guestComment.getResponse().getContentAsString())
            .path("id")
            .asText();
    Cookie member = login("demo-member-2@townpet.local");

    mockMvc
        .perform(
            patch(
                    "/api/v1/publications/{publicationId}/comments/{commentId}",
                    publicationId,
                    commentId)
                .cookie(member)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"version\":0,\"body\":\"회원이 바꾼 댓글\"}"))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("COMMENT_OWNERSHIP"));
    mockMvc
        .perform(
            delete(
                    "/api/v1/publications/{publicationId}/comments/{commentId}",
                    publicationId,
                    commentId)
                .cookie(member)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"version\":0}"))
        .andExpect(status().isForbidden());
    mockMvc
        .perform(get("/api/v1/publications/{publicationId}/comments", publicationId))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items.length()").value(1))
        .andExpect(jsonPath("$.items[0].body").value("비회원 댓글"));
  }

  @Test
  void membersAndGuestsCanInteractWithGuestAuthoredPublications() throws Exception {
    String publicationId = createGuestPublication();
    Cookie member = login("demo-member-2@townpet.local");

    createComment(publicationId, member, "비회원 글에 남기는 회원 댓글");
    mockMvc
        .perform(
            post("/api/guest/posts/{publicationId}/comments", publicationId)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"password\":\"guest-password\",\"body\":\"비회원 글에 남기는 비회원 댓글\"}"))
        .andExpect(status().isCreated());
    mockMvc
        .perform(
            put("/api/v1/publications/{publicationId}/reaction", publicationId)
                .cookie(member)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"active\":true}"))
        .andExpect(status().isOk());
    mockMvc
        .perform(
            put("/api/v1/publications/{publicationId}/bookmark", publicationId)
                .cookie(member)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"active\":true}"))
        .andExpect(status().isOk());
    mockMvc
        .perform(get("/api/v1/publications/{publicationId}/comments", publicationId))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items.length()").value(2));
  }

  @Test
  void aReplyNotifiesTheCommenterUnlessTheyAlreadyHearAboutItAsTheAuthor() throws Exception {
    Cookie author = login("demo-member-1@townpet.local");
    String publicationId = createPublication(author);
    String byOther = createComment(publicationId, login("demo-member-2@townpet.local"), "첫 댓글");
    String byAuthor = createComment(publicationId, author, "글쓴이 댓글");
    Cookie replier = login("demo-member-3@townpet.local");

    reply(publicationId, replier, byOther);
    reply(publicationId, replier, byAuthor);

    // The author hears of the first comment and of both replies, each time once.
    assertThat(SentNotifications.of(jdbc, "/posts/" + publicationId + "#comments"))
        .containsExactly(
            "demo-member-1@townpet.local COMMENT",
            "demo-member-1@townpet.local COMMENT",
            "demo-member-1@townpet.local COMMENT",
            "demo-member-2@townpet.local REPLY");
    assertThat(
            jdbc.queryForList(
                "SELECT DISTINCT body FROM notification WHERE target_path = ?",
                String.class,
                "/posts/" + publicationId + "#comments"))
        .containsExactly("글 제목: 댓글 대상 글");
  }

  @Test
  void answeringAReplyTellsItsWriterEvenWhenTheFirstCommentIsGone() throws Exception {
    String publicationId = createPublication(login("demo-member-3@townpet.local"));
    Cookie second = login("demo-member-2@townpet.local");
    Cookie third = login("demo-member-1@townpet.local");
    String first = createComment(publicationId, second, "첫 댓글");
    String answer = reply(publicationId, third, first);
    String path = "/posts/" + publicationId + "#comments";

    reply(publicationId, second, answer);
    assertThat(SentNotifications.of(jdbc, path)).contains("demo-member-1@townpet.local REPLY");

    jdbc.update("UPDATE engagement_comment SET lifecycle = 'DELETED' WHERE id = ?::uuid", first);
    reply(publicationId, second, answer);
    assertThat(SentNotifications.of(jdbc, path).stream().filter("demo-member-1@townpet.local REPLY"::equals))
        .hasSize(2);
  }

  @Test
  void aMemberLikesACommentOnceAndEveryoneSeesTheCount() throws Exception {
    Cookie author = login("demo-member-2@townpet.local");
    Cookie reader = login("demo-member-1@townpet.local");
    String publicationId = createPublication(author);
    String commentId = createComment(publicationId, author, "좋은 정보예요");

    like(publicationId, commentId, reader, true).andExpect(jsonPath("$.count").value(1));
    like(publicationId, commentId, reader, true)
        .andExpect(jsonPath("$.active").value(true))
        .andExpect(jsonPath("$.count").value(1));
    mockMvc
        .perform(get("/api/v1/publications/{id}/comments", publicationId).cookie(reader))
        .andExpect(jsonPath("$.items[0].likeCount").value(1))
        .andExpect(jsonPath("$.items[0].liked").value(true));
    mockMvc
        .perform(get("/api/v1/publications/{id}/comments", publicationId))
        .andExpect(jsonPath("$.items[0].likeCount").value(1))
        .andExpect(jsonPath("$.items[0].liked").value(false));
    like(publicationId, commentId, reader, false)
        .andExpect(jsonPath("$.active").value(false))
        .andExpect(jsonPath("$.count").value(0));

    String otherPost = createPublication(author);
    like(otherPost, commentId, reader, true).andExpect(status().isNotFound());
    jdbc.update(
        "INSERT INTO relationship_block (id, blocker_member_id, blocked_member_id, created_at)"
            + " SELECT gen_random_uuid(), ?, id, now() FROM member_account"
            + " WHERE email = 'demo-member-2@townpet.local'",
        MEMBER_ID);
    like(publicationId, commentId, reader, true).andExpect(status().isNotFound());
  }

  private ResultActions like(String publicationId, String commentId, Cookie session, boolean active)
      throws Exception {
    return mockMvc.perform(
        put("/api/v1/publications/{id}/comments/{commentId}/like", publicationId, commentId)
            .cookie(session)
            .with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"active\":" + active + "}"));
  }

  private String reply(String publicationId, Cookie session, String parentId) throws Exception {
    MvcResult result = mockMvc
        .perform(
            post("/api/v1/publications/{publicationId}/comments", publicationId)
                .cookie(session)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"body\":\"답글\",\"parentCommentId\":\"" + parentId + "\"}"))
        .andExpect(status().isCreated())
        .andReturn();
    return new com.fasterxml.jackson.databind.ObjectMapper()
        .readTree(result.getResponse().getContentAsString())
        .path("id")
        .asText();
  }

  private String createGuestPublication() throws Exception {
    MvcResult result =
        mockMvc
            .perform(
                post("/api/guest/posts")
                    .with(csrf())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(
                        "{\"password\":\"guest-password-123\",\"title\":\"비회원 글\",\"body\":\"본문\"}"))
            .andExpect(status().isCreated())
            .andReturn();
    return new com.fasterxml.jackson.databind.ObjectMapper()
        .readTree(result.getResponse().getContentAsString())
        .path("id")
        .asText();
  }

  private String createPublication(Cookie session) throws Exception {
    MvcResult result =
        mockMvc
            .perform(
                post("/api/v1/publications")
                    .cookie(session)
                    .with(csrf())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(
                        "{\"title\":\"댓글 대상 글\",\"body\":\"댓글을 남겨 주세요.\"}"))
            .andExpect(status().isCreated())
            .andExpect(header().string("Location", startsWith("/api/v1/publications/")))
            .andReturn();
    return new com.fasterxml.jackson.databind.ObjectMapper()
        .readTree(result.getResponse().getContentAsString())
        .path("id")
        .asText();
  }

  private String createComment(String publicationId, Cookie session, String body) throws Exception {
    MvcResult result =
        mockMvc
            .perform(
                post("/api/v1/publications/{publicationId}/comments", publicationId)
                    .cookie(session)
                    .with(csrf())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"body\":\"" + body + "\"}"))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.body").value(body))
            .andExpect(jsonPath("$.version").value(0))
            .andReturn();
    return new com.fasterxml.jackson.databind.ObjectMapper()
        .readTree(result.getResponse().getContentAsString())
        .path("id")
        .asText();
  }

  private Cookie login(String email) throws Exception {
    MvcResult result =
        mockMvc
            .perform(
                post("/api/v1/auth/sessions")
                    .with(csrf())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"email\":\"" + email + "\",\"password\":\"townpet-demo-123!\"}"))
            .andExpect(status().isCreated())
            .andReturn();
    return Objects.requireNonNull(result.getResponse().getCookie("SESSION"));
  }

  private record CookiePair(Cookie author, Cookie other) {}
}
