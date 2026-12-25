package com.townpet.discovery;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.townpet.support.PostgresTestContainer;
import java.time.OffsetDateTime;
import java.util.UUID;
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
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@Tag("integration")
class BreedLoungeFeedIntegrationTest {
  private static final UUID MEMBER_ID = UUID.fromString("00000000-0000-4000-8000-000000000201");
  private static final String PATH = "/api/lounges/breeds/{breedCode}/posts";

  @DynamicPropertySource
  static void databaseProperties(DynamicPropertyRegistry registry) {
    PostgresTestContainer.register(registry);
  }

  @Autowired MockMvc mockMvc;
  @Autowired JdbcTemplate jdbc;

  private final UUID inTitle = UUID.randomUUID();
  private final UUID inBody = UUID.randomUUID();

  @BeforeEach
  void seed() {
    jdbc.update("DELETE FROM publication");
    insert(inTitle, "골든 리트리버 산책", "오늘 기록", "2026-08-10T10:02:00Z");
    insert(inBody, "산책 후기", "우리 골든 리트리버가 좋아해요", "2026-08-10T10:01:00Z");
    insert(UUID.randomUUID(), "말티즈 미용", "다른 품종 글", "2026-08-10T10:03:00Z");
  }

  @Test
  void listsOnlyPostsThatNameTheBreedAcrossCursorPages() throws Exception {
    String body =
        mockMvc
            .perform(get(PATH, "golden-retriever").queryParam("limit", "1"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.items.length()").value(1))
            .andExpect(jsonPath("$.items[0].id").value(inTitle.toString()))
            .andExpect(jsonPath("$.page.hasNext").value(true))
            .andReturn()
            .getResponse()
            .getContentAsString();
    String cursor = com.jayway.jsonpath.JsonPath.read(body, "$.page.nextCursor");

    mockMvc
        .perform(
            get(PATH, "golden-retriever").queryParam("limit", "1").queryParam("cursor", cursor))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items.length()").value(1))
        .andExpect(jsonPath("$.items[0].id").value(inBody.toString()))
        .andExpect(jsonPath("$.page.hasNext").value(false));
  }

  @Test
  void ignoresACallerSuppliedQuery() throws Exception {
    mockMvc
        .perform(get(PATH, "golden-retriever").queryParam("query", "말티즈"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items.length()").value(2));
  }

  @Test
  void rejectsAnUnknownBreed() throws Exception {
    mockMvc.perform(get(PATH, "unknown-breed")).andExpect(status().isNotFound());
  }

  private void insert(UUID id, String title, String body, String createdAt) {
    OffsetDateTime timestamp = OffsetDateTime.parse(createdAt);
    jdbc.update(
        "INSERT INTO publication (id, author_member_id, type, title, body, "
            + "lifecycle, created_at, updated_at, version) "
            + "VALUES (?, ?, 'FREE_BOARD', ?, ?, 'ACTIVE', ?, ?, 0)",
        id,
        MEMBER_ID,
        title,
        body,
        timestamp,
        timestamp);
  }
}
