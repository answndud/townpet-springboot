package com.townpet.publication;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.townpet.support.PostgresSpringTest;
import jakarta.servlet.http.Cookie;
import java.util.Objects;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** Posts and comments can be changed for seven days and deleted at any time. */
@PostgresSpringTest
class EditWindowTest {
  private static final String TEXT = "\"title\":\"고친 글\",\"body\":\"고친 본문\"";
  private static final String GUEST = "\"password\":\"guest-password\",";

  @Autowired private MockMvc mockMvc;
  @Autowired private JdbcTemplate jdbc;
  private Cookie member;

  @BeforeEach
  void signIn() throws Exception {
    member =
        Objects.requireNonNull(
            mockMvc
                .perform(
                    post("/api/v1/auth/sessions")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                            "{\"email\":\"demo-member-1@townpet.local\","
                                + "\"password\":\"townpet-demo-123!\"}"))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getCookie("SESSION"));
  }

  @Test
  void aMembersPost() throws Exception {
    String id = create("/api/v1/publications", member, "{" + TEXT + "}");
    age("publication", id, "6 days 23 hours");
    send(put("/api/v1/publications/" + id), member, "{" + TEXT + ",\"version\":0}")
        .andExpect(status().isOk());

    age("publication", id, "7 days 1 minute");
    refused(put("/api/v1/publications/" + id), member, "{" + TEXT + ",\"version\":1}");
    refused(patch("/api/posts/" + id), member, "{" + TEXT + ",\"version\":1}");
    send(delete("/api/v1/publications/" + id), member, "{\"version\":1}")
        .andExpect(status().isNoContent());
  }

  @Test
  void aGuestsPost() throws Exception {
    String id = create("/api/guest/posts", null, "{" + GUEST + TEXT + "}");
    age("publication", id, "6 days 23 hours");
    send(patch("/api/guest/posts/" + id), null, "{" + GUEST + TEXT + ",\"version\":0}")
        .andExpect(status().isOk());

    age("publication", id, "7 days 1 minute");
    refused(patch("/api/guest/posts/" + id), null, "{" + GUEST + TEXT + ",\"version\":1}");
    send(delete("/api/guest/posts/" + id), null, "{" + GUEST + "\"version\":1}")
        .andExpect(status().isOk());
  }

  @Test
  void aMembersComment() throws Exception {
    String post = create("/api/v1/publications", member, "{" + TEXT + "}");
    String comments = "/api/v1/publications/" + post + "/comments";
    String id = create(comments, member, "{\"body\":\"댓글\"}");
    String edit = "{\"body\":\"고친 댓글\",\"version\":";
    age("engagement_comment", id, "6 days 23 hours");
    send(patch(comments + "/" + id), member, edit + "0}").andExpect(status().isOk());

    age("engagement_comment", id, "7 days 1 minute");
    refused(patch(comments + "/" + id), member, edit + "1}");
    refused(patch("/api/comments/" + id), member, edit + "1}");
    send(delete(comments + "/" + id), member, "{\"version\":1}").andExpect(status().isNoContent());
  }

  @Test
  void aGuestsComment() throws Exception {
    String post = create("/api/v1/publications", member, "{" + TEXT + "}");
    String comments = "/api/guest/posts/" + post + "/comments";
    String id = create(comments, null, "{" + GUEST + "\"body\":\"댓글\"}");
    String edit = "{" + GUEST + "\"body\":\"고친 댓글\",\"version\":";
    age("engagement_comment", id, "6 days 23 hours");
    send(patch(comments + "/" + id), null, edit + "0}").andExpect(status().isOk());

    age("engagement_comment", id, "7 days 1 minute");
    refused(patch(comments + "/" + id), null, edit + "1}");
    send(delete(comments + "/" + id), null, "{" + GUEST + "\"version\":1}")
        .andExpect(status().is2xxSuccessful());
  }

  @Test
  void anOldPostTakesNoNewPhotoButLetsOneGo() throws Exception {
    String post = create("/api/v1/publications", member, "{" + TEXT + "}");
    UUID photo = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO upload_asset (id, owner_member_id, object_key, checksum_sha256, content_type,"
            + " byte_size, status, expires_at, created_at, updated_at, version)"
            + " VALUES (?, '00000000-0000-4000-8000-000000000201', 'uploads/edit-window', ?,"
            + " 'image/jpeg', 10, 'READY', now() + interval '1 hour', now(), now(), 0)",
        photo,
        "a".repeat(64));
    age("publication", post, "7 days 1 minute");

    refused(
        post("/api/v1/media/uploads/" + photo + "/attachments/publications/" + post), member, "{}");
    jdbc.update(
        "UPDATE upload_asset SET status = 'ATTACHED', publication_id = ? WHERE id = ?",
        UUID.fromString(post),
        photo);
    send(delete("/api/v1/media/uploads/" + photo), member, "{}")
        .andExpect(status().is2xxSuccessful());
  }

  private void refused(MockHttpServletRequestBuilder request, Cookie session, String body)
      throws Exception {
    send(request, session, body)
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("EDIT_WINDOW_CLOSED"));
  }

  private String create(String path, Cookie session, String body) throws Exception {
    return JsonPath.read(
        send(post(path), session, body)
            .andExpect(status().isCreated())
            .andReturn()
            .getResponse()
            .getContentAsString(),
        "$.id");
  }

  private ResultActions send(MockHttpServletRequestBuilder request, Cookie session, String body)
      throws Exception {
    if (session != null) request.cookie(session);
    return mockMvc.perform(
        request.with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body));
  }

  private void age(String table, String id, String age) {
    jdbc.update(
        "UPDATE " + table + " SET created_at = now() - CAST(? AS interval) WHERE id = ?",
        age,
        UUID.fromString(id));
  }
}
