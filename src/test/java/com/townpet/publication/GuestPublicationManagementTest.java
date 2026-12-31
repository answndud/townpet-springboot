package com.townpet.publication;

import static org.hamcrest.Matchers.hasItem;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** No request here carries a cookie, as from another device than the one that wrote the post. */
@PostgresSpringTest
class GuestPublicationManagementTest {
  @Autowired private MockMvc mockMvc;
  @Autowired private JdbcTemplate jdbc;

  @Test
  void onlyThePasswordOfThePostManagesIt() throws Exception {
    String mine = write("my-password-1", "198.51.100.21");
    String other = write("other-password", "198.51.100.21");

    send(edit(mine, "other-password", 0), "198.51.100.22", 401);
    send(remove(mine, "other-password", 0), "198.51.100.22", 401);
    send(edit(mine, "my-password-1", 0), "198.51.100.22", 200);
    send(edit(mine, "my-password-1", 0), "198.51.100.22", 409);
    send(remove(mine, "my-password-1", 1), "198.51.100.22", 200);
    mockMvc.perform(get("/api/v1/publications/" + mine)).andExpect(status().isNotFound());
    mockMvc.perform(get("/api/v1/publications/" + other)).andExpect(status().isOk());
  }

  @Test
  void olderPostsThatShareOneAuthorKeepTheirPassword() throws Exception {
    String first = write("shared-password", "198.51.100.31");
    String second = write("another-password", "198.51.100.31");
    jdbc.update(
        "UPDATE publication SET guest_author_id = (SELECT guest_author_id FROM publication WHERE id = ?)"
            + " WHERE id = ?",
        UUID.fromString(first),
        UUID.fromString(second));

    send(remove(first, "shared-password", 0), "198.51.100.32", 200);
    send(edit(second, "shared-password", 0), "198.51.100.32", 200);
  }

  @Test
  void guessingStopsTheGuesserButNotTheWriter() throws Exception {
    String mine = write("my-password-1", "198.51.100.41");
    for (int attempt = 0; attempt < 20; attempt++) {
      send(edit(mine, "wrong-password-" + attempt, 0), "198.51.100.42", 401);
    }
    send(edit(mine, "my-password-1", 0), "198.51.100.42", 429);
    send(remove(mine, "my-password-1", 0), "198.51.100.42", 429);
    send(edit(mine, "my-password-1", 0), "198.51.100.41", 200);
  }

  @Test
  void aMembersPostHasNoGuestPassword() throws Exception {
    UUID member = UUID.randomUUID();
    UUID post = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO member_account (id, email, nickname) VALUES (?, 'writer@example.com', '글쓴 회원')",
        member);
    jdbc.update(
        "INSERT INTO publication (id, author_member_id, type, title, body, lifecycle, created_at, updated_at, version)"
            + " VALUES (?, ?, 'FREE_BOARD', '제목', '본문', 'ACTIVE', now(), now(), 0)",
        post,
        member);
    send(edit(post.toString(), "any-password", 0), "198.51.100.51", 403);
    send(remove(post.toString(), "any-password", 0), "198.51.100.51", 403);
  }

  @Test
  void aPostStaysOnTheBoardItWasWrittenForAfterAnEdit() throws Exception {
    String id =
        JsonPath.read(
            send(
                post("/api/guest/posts")
                    .content(
                        "{\"password\":\"my-password-1\",\"title\":\"강아지 질문\",\"body\":\"본문\","
                            + "\"type\":\"QA_QUESTION\",\"animalInterestCode\":\"DOG\","
                            + "\"animalCommunityCodes\":[\"DOG\"]}"),
                "198.51.100.61",
                201),
            "$.id");
    assertOnDogQuestions(id);

    send(edit(id, "my-password-1", 0), "198.51.100.61", 200);
    assertOnDogQuestions(id);
    mockMvc
        .perform(get("/api/v1/publications/" + id))
        .andExpect(jsonPath("$.animalInterestCode").value("DOG"))
        .andExpect(jsonPath("$.type").value("QA_QUESTION"));
  }

  private void assertOnDogQuestions(String id) throws Exception {
    mockMvc
        .perform(get("/api/v1/communities/dog/feed").param("board", "questions"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items[*].id", hasItem(id)));
  }

  private String write(String password, String address) throws Exception {
    return JsonPath.read(
        send(
            post("/api/guest/posts")
                .content("{\"password\":\"" + password + "\",\"title\":\"비회원 글\",\"body\":\"본문\"}"),
            address,
            201),
        "$.id");
  }

  private static MockHttpServletRequestBuilder edit(String id, String password, int version) {
    return patch("/api/guest/posts/" + id)
        .content(
            "{\"password\":\"" + password + "\",\"title\":\"고친 글\",\"body\":\"고친 본문\",\"version\":" + version + "}");
  }

  private static MockHttpServletRequestBuilder remove(String id, String password, int version) {
    return delete("/api/guest/posts/" + id)
        .content("{\"password\":\"" + password + "\",\"version\":" + version + "}");
  }

  private String send(MockHttpServletRequestBuilder request, String address, int expected)
      throws Exception {
    return mockMvc
        .perform(
            request
                .with(csrf())
                .with(
                    raw -> {
                      raw.setRemoteAddr(address);
                      return raw;
                    })
                .contentType(MediaType.APPLICATION_JSON))
        .andExpect(status().is(expected))
        .andReturn()
        .getResponse()
        .getContentAsString();
  }
}
