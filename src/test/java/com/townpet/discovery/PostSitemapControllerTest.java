package com.townpet.discovery;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.townpet.support.PostgresSpringTest;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.lang.Nullable;
import org.springframework.test.web.servlet.MockMvc;

@PostgresSpringTest
class PostSitemapControllerTest {
  private static final UUID MEMBER = UUID.fromString("00000000-0000-4000-8000-000000000201");

  @Autowired MockMvc mockMvc;
  @Autowired JdbcTemplate jdbc;

  @Test
  void listsPublicMemberPostsButNotGuestOrDeletedOnes() throws Exception {
    UUID guest = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO guest_author (id, public_id, management_password_hash) VALUES (?, ?, 'x')",
        guest,
        UUID.randomUUID());
    UUID memberPost = insertPost(MEMBER, null, "ACTIVE");
    UUID guestPost = insertPost(null, guest, "ACTIVE");
    UUID deletedPost = insertPost(MEMBER, null, "DELETED");

    String xml =
        mockMvc
            .perform(get("/sitemap-posts.xml"))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();

    assertThat(xml)
        .contains(
            "<loc>https://townpet.cloud/posts/"
                + memberPost
                + "</loc><lastmod>2026-08-10T10:00:00Z</lastmod>")
        .doesNotContain(guestPost.toString())
        .doesNotContain(deletedPost.toString());
  }

  private UUID insertPost(@Nullable UUID member, @Nullable UUID guest, String lifecycle) {
    UUID id = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO publication (id, author_member_id, guest_author_id, type, title, body, "
            + "lifecycle, created_at, updated_at, version) "
            + "VALUES (?, ?, ?, 'FREE_BOARD', '제목', '본문', ?, '2026-08-10T10:00:00Z', "
            + "'2026-08-10T10:00:00Z', 0)",
        id,
        member,
        guest,
        lifecycle);
    return id;
  }
}
