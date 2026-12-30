package com.townpet.discovery;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.townpet.support.PostgresSpringTest;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@PostgresSpringTest
class FollowingFeedAndNicknameTest {
  @Autowired MockMvc mockMvc;
  @Autowired JdbcTemplate jdbc;

  @Test
  void showsPostsOfFollowedMembersUnlessTheyHideThemOrBlocked() throws Exception {
    UUID reader = member("reader");
    UUID followed = member("followed");
    UUID hiding = member("hiding");
    UUID blocking = member("blocking");
    UUID stranger = member("stranger");
    for (UUID author : new UUID[] {followed, hiding, blocking, stranger}) post(author, "하나");
    post(followed, "둘");
    for (UUID author : new UUID[] {followed, hiding, blocking})
      jdbc.update(
          "INSERT INTO relationship_follow VALUES (gen_random_uuid(), ?, ?, now())",
          reader,
          author);
    jdbc.update(
        "INSERT INTO member_profile (member_id, show_public_posts) VALUES (?, false)", hiding);
    jdbc.update(
        "INSERT INTO relationship_block VALUES (gen_random_uuid(), ?, ?, now())",
        blocking,
        reader);

    String first =
        feed(reader, "?limit=1")
            .andExpect(jsonPath("$.items[0].title").value("둘"))
            .andReturn()
            .getResponse()
            .getContentAsString();
    feed(reader, "?limit=1&cursor=" + JsonPath.read(first, "$.page.nextCursor"))
        .andExpect(jsonPath("$.items[0].authorId").value(followed.toString()))
        .andExpect(jsonPath("$.items[0].title").value("하나"))
        .andExpect(jsonPath("$.page.hasNext").value(false));
    feed(stranger, "").andExpect(jsonPath("$.items").isEmpty());
  }

  @Test
  void aNicknameChangesOnceInThirtyDaysByTheSignUpRules() throws Exception {
    UUID member = member("before");
    member("taken_name");
    rename(member, "운영자짱").andExpect(jsonPath("$.code").value("NICKNAME_NOT_ALLOWED"));
    rename(member, "TAKEN_name").andExpect(jsonPath("$.code").value("NICKNAME_TAKEN"));
    rename(member, "after_name")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.nickname").value("after_name"));
    rename(member, "again_name")
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("NICKNAME_CHANGED_RECENTLY"));
    jdbc.update(
        "UPDATE member_account SET nickname_changed_at = now() - interval '31 days' WHERE id = ?",
        member);
    rename(member, "again_name").andExpect(status().isOk());
  }

  private ResultActions feed(UUID member, String query) throws Exception {
    return mockMvc
        .perform(
            get("/api/v1/discovery/following" + query)
                .with(user(member.toString()).roles("MEMBER")))
        .andExpect(status().isOk());
  }

  private ResultActions rename(UUID member, String nickname) throws Exception {
    return mockMvc.perform(
        put("/api/v1/members/me/nickname")
            .with(user(member.toString()).roles("MEMBER"))
            .with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"nickname\":\"" + nickname + "\"}"));
  }

  private UUID member(String nickname) {
    UUID id = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO member_account (id, email, nickname) VALUES (?, ?, ?)",
        id,
        id + "@example.com",
        nickname);
    return id;
  }

  private void post(UUID host, String title) {
    jdbc.update(
        "INSERT INTO publication (id, author_member_id, type, title, body, lifecycle, version,"
            + " created_at, updated_at) VALUES (gen_random_uuid(), ?, 'FREE_BOARD', ?, '내용',"
            + " 'ACTIVE', 0, clock_timestamp(), clock_timestamp())",
        host,
        title);
  }
}
