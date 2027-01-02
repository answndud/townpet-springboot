package com.townpet.publication;

import static org.assertj.core.api.Assertions.assertThat;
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
import jakarta.servlet.http.Cookie;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

@PostgresSpringTest
class PublicationControllerTest {
  private static final UUID MEMBER_ID = UUID.fromString("00000000-0000-4000-8000-000000000201");
  private static final UUID NEIGHBORHOOD_ID =
      UUID.fromString("00000000-0000-4000-8000-000000000101");

  private static final UUID BUSY_POST_ID =
      UUID.fromString("00000000-0000-4000-8000-000000000321");

  @Autowired MockMvc mockMvc;
  @Autowired JdbcTemplate jdbc;

  @BeforeEach
  void resetPublicationState() {
    // V021/V022 contain public catalog demo rows; isolate publication feed
    // assertions from those rows because /api/v1/discovery is now an aggregate discovery endpoint.
    jdbc.update("DELETE FROM content_animal_community");
    jdbc.update("DELETE FROM gathering_participant");
    jdbc.update("DELETE FROM gathering");
    jdbc.update("DELETE FROM market_listing");
    jdbc.update("DELETE FROM local_resource");
    jdbc.update("DELETE FROM relationship_block");
    jdbc.update("DELETE FROM engagement_reaction");
    jdbc.update("DELETE FROM publication");
    jdbc.update("DELETE FROM member_profile WHERE member_id = ?", MEMBER_ID);
    jdbc.update(
        "INSERT INTO member_profile (member_id, bio, neighborhood_id, updated_at) "
            + "VALUES (?, '', ?, CURRENT_TIMESTAMP)",
        MEMBER_ID,
        NEIGHBORHOOD_ID);
  }

  @Test
  void legacyPostsApiUsesTheSamePublicationLifecycle() throws Exception {
    Cookie author = login();
    MvcResult created =
        mockMvc
            .perform(
                post("/api/posts")
                    .cookie(author)
                    .with(csrf())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"title\":\"레거시 제목\",\"body\":\"레거시 본문\"}"))
            .andExpect(status().isCreated())
            .andReturn();
    String publicationId =
        new com.fasterxml.jackson.databind.ObjectMapper()
            .readTree(created.getResponse().getContentAsString())
            .path("id")
            .asText();

    mockMvc
        .perform(get("/api/posts/{id}", publicationId))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.title").value("레거시 제목"));
    mockMvc
        .perform(
            patch("/api/posts/{id}", publicationId)
                .cookie(author)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"title\":\"변경 제목\",\"body\":\"변경 본문\",\"version\":0}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.title").value("변경 제목"));
  }

  @Test
  void memberCreatesPublicationAndGuestReadsDirectDetail() throws Exception {
    Cookie session = login();
    MvcResult created =
        mockMvc
            .perform(
                post("/api/v1/publications")
                    .cookie(session)
                    .with(csrf())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(
                        """
                        {
                          "title": "  함께 걷기 좋은 길  ",
                          "body": "  저녁 산책 정보를 나눠요.  "
                        }
                        """))
            .andExpect(status().isCreated())
            .andExpect(
                header()
                    .string("Location", org.hamcrest.Matchers.startsWith("/api/v1/publications/")))
            .andExpect(jsonPath("$.type").value("FREE_BOARD"))
            .andExpect(jsonPath("$.lifecycle").value("ACTIVE"))
            .andExpect(jsonPath("$.title").value("함께 걷기 좋은 길"))
            .andExpect(jsonPath("$.body").value("저녁 산책 정보를 나눠요."))
            .andReturn();

    String id = Objects.requireNonNull(created.getResponse().getContentAsString());
    String publicationId =
        new com.fasterxml.jackson.databind.ObjectMapper().readTree(id).path("id").asText();
    assertThat(UUID.fromString(publicationId).version()).isEqualTo(7);
    assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM publication", Integer.class)).isEqualTo(1);

    mockMvc
        .perform(get("/api/v1/publications/{publicationId}", publicationId))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.authorId").value(MEMBER_ID.toString()))
        .andExpect(jsonPath("$.title").value("함께 걷기 좋은 길"));
  }

  @Test
  void animalCommunityFeedKeepsAnimalAndBoardBoundaries() throws Exception {
    Cookie session = login();
    MvcResult created =
        mockMvc
            .perform(
                post("/api/v1/publications")
                    .cookie(session)
                    .with(csrf())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(
                        """
                        {
                          "title": "강아지 질문",
                          "body": "강아지 산책 질문입니다.",
                          "type": "QA_QUESTION",
                          "animalCommunityCodes": ["DOG", "CAT"]
                        }
                        """))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.animalCommunityCodes[0]").value("DOG"))
            .andExpect(jsonPath("$.animalCommunityCodes[1]").value("CAT"))
            .andReturn();
    String publicationId =
        new com.fasterxml.jackson.databind.ObjectMapper()
            .readTree(created.getResponse().getContentAsString())
            .path("id")
            .asText();

    mockMvc
        .perform(
            put("/api/v1/publications/{publicationId}", publicationId)
                .cookie(session)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {
                      "title": "강아지 질문 수정",
                      "body": "기존 다중 동물 태그를 유지합니다.",
                      "version": 0
                    }
                    """))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.animalCommunityCodes[0]").value("DOG"))
        .andExpect(jsonPath("$.animalCommunityCodes[1]").value("CAT"));

    mockMvc
        .perform(get("/api/v1/communities/dog/feed?board=questions"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.animalCode").value("dog"))
        .andExpect(jsonPath("$.board").value("questions"))
        .andExpect(jsonPath("$.items[0].title").value("강아지 질문 수정"))
        .andExpect(jsonPath("$.items[0].animalCode").value("DOG"));

    mockMvc
        .perform(get("/api/v1/communities/cat/feed?board=questions"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items[0].title").value("강아지 질문 수정"))
        .andExpect(jsonPath("$.items[0].animalCode").value("CAT"));

    mockMvc
        .perform(
            post("/api/v1/publications")
                .cookie(session)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {
                      "title": "잘못된 태그",
                      "body": "알 수 없는 동물 코드는 거부합니다.",
                      "animalCommunityCodes": ["NOT_AN_ANIMAL"]
                    }
                    """))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
  }

  @Test
  void everyKindOfReviewIsOnTheReviewBoardOfItsAnimal() throws Exception {
    Cookie session = login();
    for (String type : new String[] {"FOOD_REVIEW", "PLACE_REVIEW"}) {
      mockMvc
          .perform(
              post("/api/v1/publications")
                  .cookie(session)
                  .with(csrf())
                  .contentType(MediaType.APPLICATION_JSON)
                  .content(
                      "{\"title\":\"%s\",\"body\":\"리뷰 본문\",\"type\":\"%s\",\"animalCommunityCodes\":[\"SNAKE\"]}"
                          .formatted(type, type)))
          .andExpect(status().isCreated())
          .andExpect(jsonPath("$.type").value(type));
    }
    mockMvc
        .perform(get("/api/v1/communities/snake/feed?board=product-reviews"))
        .andExpect(jsonPath("$.items.length()").value(2));
    mockMvc
        .perform(get("/api/v1/discovery?type=FOOD_REVIEW"))
        .andExpect(jsonPath("$.items.length()").value(1))
        .andExpect(jsonPath("$.items[0].title").value("FOOD_REVIEW"));
  }

  @Test
  void commonBoardFeedIsSharedAndNotNestedUnderAnimalBoards() throws Exception {
    Cookie session = login();
    mockMvc
        .perform(
            post("/api/v1/marketplace/listings")
                .cookie(session)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {
                      "kind": "SELL",
                      "title": "공통 거래 게시판 글",
                      "description": "모든 동물 가족이 볼 수 있는 거래 글입니다.",
                      "priceKrw": 10000
                    }
                    """))
        .andExpect(status().isCreated());

    mockMvc
        .perform(get("/api/v1/boards/marketplace/feed"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items[0].title").value("공통 거래 게시판 글"))
        .andExpect(jsonPath("$.items[0].kind").value("MARKETPLACE"));

    mockMvc
        .perform(get("/api/v1/boards/all/feed"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items[0].title").value("공통 거래 게시판 글"));

    mockMvc
        .perform(get("/api/v1/communities/dog/feed").queryParam("board", "marketplace"))
        .andExpect(status().isNotFound());

    mockMvc
        .perform(get("/api/v1/communities/dog/feed"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items").isEmpty());
  }

  @Test
  void creationRequiresAuthenticationAndValidInput() throws Exception {
    mockMvc
        .perform(
            post("/api/v1/publications")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"title\":\"동네 산책 모임\",\"body\":\"주말 아침에 만나요.\"}"))
        .andExpect(status().isUnauthorized());

    Cookie session = login();
    mockMvc
        .perform(
            post("/api/v1/publications")
                .cookie(session)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"title\":\"   \",\"body\":\"내용\"}"))
        .andExpect(status().isBadRequest());

    mockMvc
        .perform(
            post("/api/v1/publications")
                .cookie(session)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"title\":\"동네 산책 모임\",\"body\":\"주말 아침에 만나요.\"}"))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.title").value("동네 산책 모임"));
  }

  @AfterEach
  void removeActivityThatWouldKeepThePostFromBeingReset() {
    jdbc.update("DELETE FROM engagement_comment WHERE publication_id = ?", BUSY_POST_ID);
    jdbc.update("DELETE FROM publication_metric WHERE publication_id = ?", BUSY_POST_ID);
  }

  @Test
  void listRowsShowTheAuthorAndActivityOfEachPost() throws Exception {
    UUID quietId = UUID.fromString("00000000-0000-4000-8000-000000000320");
    insertPublicationWithAnimal(BUSY_POST_ID, "반응이 많은 글", "DOG", "2026-08-10T10:04:00Z");
    insertPublicationWithAnimal(quietId, "조용한 글", "DOG", "2026-08-10T10:03:00Z");
    jdbc.update(
        "INSERT INTO content_animal_community (content_kind, content_id, animal_code) "
            + "VALUES ('PUBLICATION', ?, 'DOG'), ('PUBLICATION', ?, 'DOG')",
        BUSY_POST_ID,
        quietId);
    insertReactions(BUSY_POST_ID, 20);
    jdbc.update(
        "INSERT INTO publication_metric (publication_id, view_count) VALUES (?, 7)", BUSY_POST_ID);
    for (String lifecycle : new String[] {"ACTIVE", "ACTIVE", "DELETED"}) {
      jdbc.update(
          "INSERT INTO engagement_comment (id, publication_id, author_member_id, body, lifecycle, "
              + "created_at, updated_at) VALUES (gen_random_uuid(), ?, ?, '댓글', ?, now(), now())",
          BUSY_POST_ID,
          MEMBER_ID,
          lifecycle);
    }
    String nickname =
        jdbc.queryForObject(
            "SELECT nickname FROM member_account WHERE id = ?", String.class, MEMBER_ID);

    for (String path : new String[] {"/api/v1/discovery", "/api/v1/communities/dog/feed"}) {
      mockMvc
          .perform(get(path))
          .andExpect(status().isOk())
          .andExpect(jsonPath("$.items[0].id").value(BUSY_POST_ID.toString()))
          .andExpect(jsonPath("$.items[0].authorNickname").value(nickname))
          .andExpect(jsonPath("$.items[0].commentCount").value(2))
          .andExpect(jsonPath("$.items[0].viewCount").value(7))
          .andExpect(jsonPath("$.items[0].recommendationCount").value(20))
          .andExpect(jsonPath("$.items[1].commentCount").value(0))
          .andExpect(jsonPath("$.items[1].viewCount").value(0))
          .andExpect(jsonPath("$.items[1].recommendationCount").value(0));
    }
    mockMvc
        .perform(get("/api/v1/discovery/popular"))
        .andExpect(jsonPath("$.items[0].commentCount").value(2))
        .andExpect(jsonPath("$.items[0].animalInterestCode").value("DOG"));
    mockMvc
        .perform(get("/api/v1/publications/{id}", BUSY_POST_ID))
        .andExpect(jsonPath("$.authorNickname").value(nickname));
    mockMvc
        .perform(get("/api/v1/publications/{id}/comments", BUSY_POST_ID))
        .andExpect(jsonPath("$.items.length()").value(2))
        .andExpect(jsonPath("$.items[0].authorNickname").value(nickname));
  }

  @Test
  void feedIsPublicAndUsesStableCursor() throws Exception {
    UUID deletedId = UUID.fromString("00000000-0000-4000-8000-000000000305");
    UUID globalNewId = UUID.fromString("00000000-0000-4000-8000-000000000304");
    UUID localOwnedId = UUID.fromString("00000000-0000-4000-8000-000000000303");
    UUID localOtherId = UUID.fromString("00000000-0000-4000-8000-000000000302");
    UUID globalOldId = UUID.fromString("00000000-0000-4000-8000-000000000301");
    insertPublication(deletedId, "삭제된 글", "DELETED", "2026-08-10T10:05:00Z");
    insertPublication(globalNewId, "새 공개 글", "ACTIVE", "2026-08-10T10:04:00Z");
    insertPublication(localOwnedId, "두 번째 공개 글", "ACTIVE", "2026-08-10T10:03:00Z");
    jdbc.update(
        "INSERT INTO content_animal_community (content_kind, content_id, animal_code) VALUES ('PUBLICATION', ?, 'DOG')",
        localOwnedId);
    insertPublication(localOtherId, "세 번째 공개 글", "ACTIVE", "2026-08-10T10:02:00Z");
    insertPublication(globalOldId, "이전 공개 글", "ACTIVE", "2026-08-10T10:01:00Z");

    MvcResult firstPage =
        mockMvc
            .perform(get("/api/v1/discovery").queryParam("limit", "1"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.items.length()").value(1))
            .andExpect(jsonPath("$.items[0].id").value(globalNewId.toString()))
            .andExpect(jsonPath("$.page.hasNext").value(true))
            .andExpect(jsonPath("$.page.nextCursor").isNotEmpty())
            .andReturn();
    String cursor =
        new com.fasterxml.jackson.databind.ObjectMapper()
            .readTree(firstPage.getResponse().getContentAsString())
            .path("page")
            .path("nextCursor")
            .asText();

    mockMvc
        .perform(get("/api/v1/discovery").queryParam("limit", "1").queryParam("cursor", cursor))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items.length()").value(1))
        .andExpect(jsonPath("$.items[0].id").value(localOwnedId.toString()))
        .andExpect(jsonPath("$.page.hasNext").value(true));

    mockMvc
        .perform(get("/api/v1/discovery").cookie(login()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items.length()").value(4))
        .andExpect(jsonPath("$.items[0].id").value(globalNewId.toString()))
        .andExpect(jsonPath("$.items[1].id").value(localOwnedId.toString()))
        .andExpect(jsonPath("$.items[2].id").value(localOtherId.toString()))
        .andExpect(jsonPath("$.items[3].id").value(globalOldId.toString()));

    mockMvc
        .perform(get("/api/v1/communities/dog/feed").cookie(login()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items[0].id").value(localOwnedId.toString()));

    mockMvc
        .perform(get("/api/v1/discovery").queryParam("cursor", "not-a-cursor"))
        .andExpect(status().isBadRequest());
  }

  @Test
  void feedKeepsGeneralPostsAndFiltersAnimalSpecificPosts() throws Exception {
    UUID generalId = UUID.fromString("00000000-0000-4000-8000-000000000321");
    UUID dogId = UUID.fromString("00000000-0000-4000-8000-000000000322");
    UUID catId = UUID.fromString("00000000-0000-4000-8000-000000000323");
    insertPublication(generalId, "일반 글", "ACTIVE", "2026-08-10T10:03:00Z");
    insertPublicationWithAnimal(dogId, "강아지 산책", "DOG", "2026-08-10T10:02:00Z");
    insertPublicationWithAnimal(catId, "고양이 놀이", "CAT", "2026-08-10T10:01:00Z");

    mockMvc
        .perform(get("/api/v1/discovery").queryParam("animals", "DOG"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items.length()").value(2))
        .andExpect(jsonPath("$.items[0].id").value(generalId.toString()))
        .andExpect(jsonPath("$.items[1].animalInterestCode").value("DOG"));

    mockMvc
        .perform(get("/api/v1/discovery").queryParam("animals", "NOPE"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items.length()").value(1))
        .andExpect(jsonPath("$.items[0].animalInterestCode").doesNotExist());
  }

  // Rolled back, because resetPublicationState leaves most of these tables alone.
  @Test
  @Transactional
  void publicFeedProjectsCommunityBoardItemsWithTheirDetailLinks() throws Exception {
    OffsetDateTime now = OffsetDateTime.parse("2026-08-10T12:00:00Z");
    jdbc.update(
        "INSERT INTO market_listing (id, owner_member_id, kind, status, title, description, price_krw, created_at, updated_at, version) "
            + "VALUES (?, ?, 'SELL', 'AVAILABLE', '이동장 판매', '깨끗하게 사용한 이동장입니다.', 20000, ?, ?, 0)",
        UUID.fromString("00000000-0000-4000-8000-000000000331"),
        MEMBER_ID,
        now,
        now);
    jdbc.update(
        "INSERT INTO adoption_listing (id, publisher_member_id, neighborhood_id, title, description, species, breed, status, created_at, updated_at, version) "
            + "VALUES (?, ?, ?, '믹스견 입양', '신중한 상담 후 입양을 진행합니다.', 'DOG', '믹스', 'OPEN', ?, ?, 0)",
        UUID.fromString("00000000-0000-4000-8000-000000000332"),
        MEMBER_ID,
        NEIGHBORHOOD_ID,
        now.minusMinutes(1),
        now.minusMinutes(1));
    jdbc.update(
        "INSERT INTO lost_found_alert (id, reporter_member_id, kind, status, title, description, last_seen_at, approx_location, created_at, updated_at, version) "
            + "VALUES (?, ?, 'LOST', 'ACTIVE', '강아지를 찾습니다', '발견하면 안전하게 제보해 주세요.', ?, ST_SetSRID(ST_MakePoint(126.9, 37.55), 4326)::geography, ?, ?, 0)",
        UUID.fromString("00000000-0000-4000-8000-000000000333"),
        MEMBER_ID,
        now,
        now.minusMinutes(2),
        now.minusMinutes(2));
    jdbc.update(
        "INSERT INTO hospital_review (id, author_member_id, hospital_name, address, rating, body, created_at, updated_at, version) "
            + "VALUES (?, ?, 'TownPet 동물병원', '서울 마포구', 5, '설명이 친절했습니다.', ?, ?, 0)",
        UUID.fromString("00000000-0000-4000-8000-000000000334"),
        MEMBER_ID,
        now.minusMinutes(3),
        now.minusMinutes(3));
    jdbc.update(
        "INSERT INTO gathering (id, host_member_id, title, description, location, starts_at, capacity, status, created_at, version) "
            + "VALUES (?, ?, '저녁 산책 모임', '천천히 함께 걸어요.', '망원나들목', ?, 8, 'ACTIVE', ?, 0)",
        UUID.fromString("00000000-0000-4000-8000-000000000335"),
        MEMBER_ID,
        now.plusYears(100),
        now.minusMinutes(4));
    jdbc.update(
        "INSERT INTO care_request (id, requester_member_id, title, description, location, starts_at, ends_at, reward_hint, status, created_at, updated_at, version) "
            + "VALUES (?, ?, '주말 돌봄 요청', '사료와 물을 확인해 주세요.', '망원동', ?, ?, NULL, 'OPEN', ?, ?, 0)",
        UUID.fromString("00000000-0000-4000-8000-000000000336"),
        MEMBER_ID,
        now.plusYears(100),
        now.plusYears(100).plusHours(2),
        now.minusMinutes(5),
        now.minusMinutes(5));
    jdbc.update(
        "INSERT INTO volunteer_opportunity (id, publisher_member_id, title, description, organization, location, starts_at, capacity, status, created_at, updated_at, version) "
            + "VALUES (?, ?, '보호소 산책 봉사', '동물 산책을 도와주세요.', 'TownPet 보호소', '마포구', ?, 10, 'OPEN', ?, ?, 0)",
        UUID.fromString("00000000-0000-4000-8000-000000000337"),
        MEMBER_ID,
        now.plusYears(100),
        now.minusMinutes(6),
        now.minusMinutes(6));
    jdbc.update(
        "INSERT INTO local_resource (id, kind, title, summary, content, source_name, source_url, updated_at) "
            + "VALUES (?, 'LOCAL_GUIDE', '산책 가이드', '동네 산책 팁입니다.', '자세한 안내입니다.', 'TownPet 운영팀', NULL, ?)",
        UUID.fromString("00000000-0000-4000-8000-000000000338"),
        now.minusMinutes(7));

    mockMvc
        .perform(get("/api/v1/discovery").queryParam("limit", "20"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items.length()").value(8))
        .andExpect(
            jsonPath("$.items[*].kind")
                .value(
                    org.hamcrest.Matchers.containsInAnyOrder(
                        "MARKETPLACE",
                        "ADOPTION",
                        "LOST_FOUND",
                        "HOSPITAL_REVIEW",
                        "GATHERING",
                        "CARE_REQUEST",
                        "VOLUNTEER",
                        "RESOURCE")))
        .andExpect(
            jsonPath("$.items[?(@.kind == 'MARKETPLACE')].href")
                .value(
                    org.hamcrest.Matchers.contains(
                        "/marketplace/00000000-0000-4000-8000-000000000331")))
        .andExpect(
            jsonPath("$.items[?(@.kind == 'ADOPTION')].animalInterestCode")
                .value(org.hamcrest.Matchers.contains("DOG")));
  }

  @Test
  void popularFeedRequiresTwentyRecommendationsAndUsesNewestFirstOrder() throws Exception {
    UUID newerEligibleId = UUID.fromString("00000000-0000-4000-8000-000000000307");
    UUID olderEligibleId = UUID.fromString("00000000-0000-4000-8000-000000000308");
    UUID belowThresholdId = UUID.fromString("00000000-0000-4000-8000-000000000309");
    UUID noRecommendationId = UUID.fromString("00000000-0000-4000-8000-000000000310");
    UUID deletedId = UUID.fromString("00000000-0000-4000-8000-000000000311");
    insertPublication(newerEligibleId, "최신 인기 글", "ACTIVE", "2026-08-10T10:12:00Z");
    insertPublication(olderEligibleId, "이전 인기 글", "ACTIVE", "2026-08-10T10:11:00Z");
    insertPublication(belowThresholdId, "추천 19개 글", "ACTIVE", "2026-08-10T10:13:00Z");
    insertPublication(noRecommendationId, "추천이 없는 글", "ACTIVE", "2026-08-10T10:14:00Z");
    insertPublication(deletedId, "삭제된 인기 글", "DELETED", "2026-08-10T10:15:00Z");

    insertReactions(newerEligibleId, 20);
    insertReactions(olderEligibleId, 21);
    insertReactions(belowThresholdId, 19);
    insertReactions(deletedId, 25);

    mockMvc
        .perform(get("/api/v1/discovery/popular"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items.length()").value(2))
        .andExpect(jsonPath("$.items[0].id").value(newerEligibleId.toString()))
        .andExpect(jsonPath("$.items[0].recommendationCount").value(20))
        .andExpect(jsonPath("$.items[0].rank").value(1))
        .andExpect(jsonPath("$.items[0].viewCount").doesNotExist())
        .andExpect(jsonPath("$.items[1].id").value(olderEligibleId.toString()))
        .andExpect(jsonPath("$.items[1].recommendationCount").value(21))
        .andExpect(jsonPath("$.items[1].rank").value(2));

    MvcResult firstPopularPage =
        mockMvc
            .perform(get("/api/v1/discovery/popular").queryParam("limit", "1"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.items.length()").value(1))
            .andExpect(jsonPath("$.items[0].id").value(newerEligibleId.toString()))
            .andExpect(jsonPath("$.page.hasNext").value(true))
            .andExpect(jsonPath("$.page.nextCursor").isNotEmpty())
            .andReturn();
    String popularCursor =
        new com.fasterxml.jackson.databind.ObjectMapper()
            .readTree(firstPopularPage.getResponse().getContentAsString())
            .path("page")
            .path("nextCursor")
            .asText();

    mockMvc
        .perform(
            get("/api/v1/discovery/popular")
                .queryParam("limit", "1")
                .queryParam("cursor", popularCursor))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items.length()").value(1))
        .andExpect(jsonPath("$.items[0].id").value(olderEligibleId.toString()))
        .andExpect(jsonPath("$.page.hasNext").value(false));
  }

  @Test
  void animalPopularFeedRequiresTwentyRecommendationsAndKeepsNewestFirstOrder() throws Exception {
    UUID newerEligibleId = UUID.fromString("00000000-0000-4000-8000-000000000312");
    UUID olderEligibleId = UUID.fromString("00000000-0000-4000-8000-000000000313");
    UUID belowThresholdId = UUID.fromString("00000000-0000-4000-8000-000000000314");
    insertPublication(newerEligibleId, "강아지 최신 인기글", "ACTIVE", "2026-08-10T10:12:00Z");
    insertPublication(olderEligibleId, "강아지 이전 인기글", "ACTIVE", "2026-08-10T10:11:00Z");
    insertPublication(belowThresholdId, "강아지 추천 19개", "ACTIVE", "2026-08-10T10:13:00Z");
    for (UUID publicationId : new UUID[] {newerEligibleId, olderEligibleId, belowThresholdId}) {
      jdbc.update(
          "INSERT INTO content_animal_community (content_kind, content_id, animal_code) VALUES ('PUBLICATION', ?, 'DOG')",
          publicationId);
    }
    insertReactions(newerEligibleId, 20);
    insertReactions(olderEligibleId, 21);
    insertReactions(belowThresholdId, 19);

    mockMvc
        .perform(
            get("/api/v1/communities/dog/feed")
                .queryParam("board", "free")
                .queryParam("sort", "POPULAR"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items.length()").value(2))
        .andExpect(jsonPath("$.items[0].id").value(newerEligibleId.toString()))
        .andExpect(jsonPath("$.items[0].recommendationCount").value(20))
        .andExpect(jsonPath("$.items[1].id").value(olderEligibleId.toString()))
        .andExpect(jsonPath("$.items[1].recommendationCount").value(21))
        .andExpect(jsonPath("$.page.hasNext").value(false));
  }

  @Test
  void blockHidesAuthorsPostFromViewerButNotFromGuests() throws Exception {
    UUID publicationId = UUID.fromString("00000000-0000-4000-8000-000000000306");
    insertPublication(publicationId, "차단 작성자 글", "ACTIVE", "2026-08-10T10:06:00Z");
    UUID viewerId = UUID.fromString("00000000-0000-4000-8000-000000000202");
    jdbc.update(
        "INSERT INTO relationship_block (id, blocker_member_id, blocked_member_id, created_at) "
            + "VALUES (?, ?, ?, CURRENT_TIMESTAMP)",
        UUID.fromString("00000000-0000-4000-8000-000000000406"),
        viewerId,
        MEMBER_ID);

    Cookie viewer = login("demo-member-2@townpet.local");
    mockMvc
        .perform(get("/api/v1/publications/{publicationId}", publicationId).cookie(viewer))
        .andExpect(status().isNotFound());
    mockMvc
        .perform(get("/api/v1/publications/{publicationId}", publicationId))
        .andExpect(status().isOk());
  }

  @Test
  void listsCarryTheStartOfABodyButSearchAllOfIt() throws Exception {
    UUID id = UUID.fromString("00000000-0000-4000-8000-000000000331");
    String body = "가".repeat(300) + "숨은단어";
    insertPublication(id, "긴 글", "ACTIVE", "2026-08-10T10:06:00Z");
    jdbc.update("UPDATE publication SET body = ? WHERE id = ?", body, id);
    jdbc.update(
        "INSERT INTO content_animal_community (content_kind, content_id, animal_code)"
            + " VALUES ('PUBLICATION', ?, 'DOG')",
        id);
    insertReactions(id, 20);

    for (String path :
        new String[] {
          "/api/v1/discovery",
          "/api/v1/discovery/popular",
          "/api/v1/communities/dog/feed",
          "/api/v1/communities/dog/feed?sort=POPULAR",
          "/api/posts"
        }) {
      mockMvc
          .perform(get(path).queryParam("query", "숨은단어"))
          .andExpect(status().isOk())
          .andExpect(jsonPath("$.items.length()").value(1))
          .andExpect(jsonPath("$.items[0].body").value("가".repeat(200)));
    }
    mockMvc
        .perform(get("/api/v1/publications/{id}", id))
        .andExpect(jsonPath("$.body").value(body));
  }

  @ParameterizedTest
  @ValueSource(booleans = {false, true})
  void aBlockHidesPostsInEveryListButKeepsGuestPosts(boolean blockedByAuthor) throws Exception {
    UUID memberPost = UUID.fromString("00000000-0000-4000-8000-000000000321");
    UUID guestPost = UUID.fromString("00000000-0000-4000-8000-000000000322");
    UUID guestAuthor = UUID.randomUUID();
    UUID viewerId = UUID.fromString("00000000-0000-4000-8000-000000000202");
    insertPublication(memberPost, "차단 관계의 글", "ACTIVE", "2026-08-10T10:06:00Z");
    insertPublication(guestPost, "비회원 글", "ACTIVE", "2026-08-10T10:05:00Z");
    jdbc.update(
        "INSERT INTO guest_author (id, public_id, management_password_hash) VALUES (?, ?, 'x')",
        guestAuthor,
        UUID.randomUUID());
    jdbc.update(
        "UPDATE publication SET author_member_id = NULL, guest_author_id = ? WHERE id = ?",
        guestAuthor,
        guestPost);
    insertReactions(memberPost, 20);
    insertReactions(guestPost, 20);
    jdbc.update(
        "INSERT INTO relationship_block (id, blocker_member_id, blocked_member_id, created_at) "
            + "VALUES (?, ?, ?, CURRENT_TIMESTAMP)",
        UUID.randomUUID(),
        blockedByAuthor ? MEMBER_ID : viewerId,
        blockedByAuthor ? viewerId : MEMBER_ID);

    Cookie viewer = login("demo-member-2@townpet.local");
    for (String path : new String[] {"/api/v1/discovery", "/api/v1/discovery/popular", "/api/posts"}) {
      mockMvc
          .perform(get(path).cookie(viewer))
          .andExpect(status().isOk())
          .andExpect(jsonPath("$.items.length()").value(1))
          .andExpect(jsonPath("$.items[0].id").value(guestPost.toString()));
      mockMvc.perform(get(path)).andExpect(jsonPath("$.items.length()").value(2));
    }
  }

  @Test
  void stylesFollowTheSavedTextAndRefuseAnythingElse() throws Exception {
    Cookie author = login("demo-member-3@townpet.local");
    String created =
        send(
            post("/api/v1/publications"),
            author,
            """
            {"title":"서식","body":"  굵은 글자  ",
             "bodyStyles":[{"start":0,"end":4,"bold":true,"color":"RED"},
                           {"start":5,"end":9,"size":"LARGE"}]}
            """,
            201);
    String id = com.jayway.jsonpath.JsonPath.read(created, "$.id");
    String path = "/api/v1/publications/" + id;
    mockMvc
        .perform(get(path))
        .andExpect(jsonPath("$.body").value("굵은 글자"))
        .andExpect(jsonPath("$.bodyStyles.length()").value(2))
        .andExpect(jsonPath("$.bodyStyles[0].start").value(0))
        .andExpect(jsonPath("$.bodyStyles[0].end").value(2))
        .andExpect(jsonPath("$.bodyStyles[0].bold").value(true))
        .andExpect(jsonPath("$.bodyStyles[0].color").value("RED"))
        .andExpect(jsonPath("$.bodyStyles[1].start").value(3))
        .andExpect(jsonPath("$.bodyStyles[1].end").value(5));

    for (String styles :
        List.of(
            "[{\"start\":0,\"end\":99,\"bold\":true}]",
            "[{\"start\":2,\"end\":2,\"bold\":true}]",
            "[{\"start\":-1,\"end\":2,\"bold\":true}]",
            "[{\"start\":0,\"end\":3,\"bold\":true},{\"start\":2,\"end\":4,\"bold\":true}]",
            "[{\"start\":0,\"end\":2,\"color\":\"url(x)\"}]",
            "[null]")) {
      send(
          post("/api/v1/publications"),
          author,
          "{\"title\":\"서식\",\"body\":\"굵은 글자\",\"bodyStyles\":" + styles + "}",
          400);
    }

    // An older page sends no styles: they stay with the same text and go with another one.
    send(put(path), author, "{\"title\":\"새 제목\",\"body\":\"굵은 글자\",\"version\":0}", 200);
    mockMvc.perform(get(path)).andExpect(jsonPath("$.bodyStyles.length()").value(2));
    send(put(path), author, "{\"title\":\"새 제목\",\"body\":\"다른 글\",\"version\":1}", 200);
    mockMvc.perform(get(path)).andExpect(jsonPath("$.bodyStyles.length()").value(0));
  }

  private String send(
      org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder request,
      Cookie session,
      String body,
      int expected)
      throws Exception {
    return mockMvc
        .perform(
            request.cookie(session).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body))
        .andExpect(status().is(expected))
        .andReturn()
        .getResponse()
        .getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
  }

  @Test
  void authorEditsAndDeletesWhileOwnershipAndVersionAreEnforced() throws Exception {
    Cookie author = login("demo-member-1@townpet.local");
    Cookie otherMember = login("demo-member-2@townpet.local");
    MvcResult created =
        mockMvc
            .perform(
                post("/api/v1/publications")
                    .cookie(author)
                    .with(csrf())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(
                        """
                        {
                          "title": "수정 전 제목",
                          "body": "수정 전 본문"
                        }
                        """))
            .andExpect(status().isCreated())
            .andReturn();
    String publicationId =
        new com.fasterxml.jackson.databind.ObjectMapper()
            .readTree(created.getResponse().getContentAsString())
            .path("id")
            .asText();

    mockMvc
        .perform(
            put("/api/v1/publications/{publicationId}", publicationId)
                .cookie(otherMember)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {"title":"가로챈 제목","body":"가로챈 본문","version":0}
                    """))
        .andExpect(status().isForbidden());

    mockMvc
        .perform(
            put("/api/v1/publications/{publicationId}", publicationId)
                .cookie(author)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {"title":"수정한 제목","body":"수정한 본문","version":0}
                    """))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.title").value("수정한 제목"))
        .andExpect(jsonPath("$.body").value("수정한 본문"))
        .andExpect(jsonPath("$.version").value(1));

    mockMvc
        .perform(
            put("/api/v1/publications/{publicationId}", publicationId)
                .cookie(author)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {"title":"오래된 수정","body":"덮어쓰면 안 됨","version":0}
                    """))
        .andExpect(status().isConflict());

    mockMvc
        .perform(
            delete("/api/v1/publications/{publicationId}", publicationId)
                .cookie(otherMember)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"version\":1}"))
        .andExpect(status().isForbidden());

    mockMvc
        .perform(
            delete("/api/v1/publications/{publicationId}", publicationId)
                .cookie(author)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"version\":0}"))
        .andExpect(status().isConflict());

    mockMvc
        .perform(
            delete("/api/v1/publications/{publicationId}", publicationId)
                .cookie(author)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"version\":1}"))
        .andExpect(status().isNoContent())
        .andExpect(header().string("ETag", "\"2\""));

    mockMvc
        .perform(get("/api/v1/publications/{publicationId}", publicationId))
        .andExpect(status().isNotFound());
    mockMvc
        .perform(get("/api/v1/discovery"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items.length()").value(0));
    assertThat(
            jdbc.queryForObject(
                "SELECT lifecycle FROM publication WHERE id = ?",
                String.class,
                UUID.fromString(publicationId)))
        .isEqualTo("DELETED");

    mockMvc
        .perform(
            post("/api/v1/publications/{publicationId}/restore", publicationId)
                .cookie(otherMember)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"version\":2}"))
        .andExpect(status().isForbidden());
    mockMvc
        .perform(get("/api/v1/publications/mine").param("deleted", "true").cookie(author))
        .andExpect(jsonPath("$.items[?(@.id == '" + publicationId + "')].version").value(2));
    mockMvc
        .perform(
            post("/api/v1/publications/{publicationId}/restore", publicationId)
                .cookie(author)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"version\":2}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.lifecycle").value("ACTIVE"))
        .andExpect(jsonPath("$.version").value(3));
    mockMvc
        .perform(get("/api/v1/publications/{publicationId}", publicationId))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.title").value("수정한 제목"));
  }

  @Test
  void myPublicationsArePagedNewestFirstWithoutGapsOrDuplicates() throws Exception {
    Cookie session = login();
    // Two posts share a timestamp, so the id decides their order across a page boundary.
    insertPublication(UUID.fromString("00000000-0000-4000-8000-0000000a0001"), "가장 오래됨", "ACTIVE", "2026-01-01T00:00:00Z");
    insertPublication(UUID.fromString("00000000-0000-4000-8000-0000000a0002"), "둘째", "ACTIVE", "2026-01-02T00:00:00Z");
    insertPublication(UUID.fromString("00000000-0000-4000-8000-0000000a0003"), "셋째 가", "ACTIVE", "2026-01-03T00:00:00Z");
    insertPublication(UUID.fromString("00000000-0000-4000-8000-0000000a0004"), "셋째 나", "ACTIVE", "2026-01-03T00:00:00Z");
    insertPublication(UUID.fromString("00000000-0000-4000-8000-0000000a0005"), "가장 최근", "ACTIVE", "2026-01-04T00:00:00Z");
    insertPublication(UUID.fromString("00000000-0000-4000-8000-0000000a0006"), "삭제됨", "DELETED", "2026-01-05T00:00:00Z");

    java.util.List<String> titles = new java.util.ArrayList<>();
    java.util.List<Integer> pageSizes = new java.util.ArrayList<>();
    String cursor = null;
    do {
      var request = get("/api/v1/publications/mine").cookie(session).param("limit", "2");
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
      body.path("items").forEach(item -> titles.add(item.path("title").asText()));
      cursor = body.path("nextCursor").isNull() ? null : body.path("nextCursor").asText();
    } while (cursor != null);

    org.assertj.core.api.Assertions.assertThat(titles)
        .containsExactly("가장 최근", "셋째 나", "셋째 가", "둘째", "가장 오래됨");
    org.assertj.core.api.Assertions.assertThat(pageSizes).containsExactly(2, 2, 1);
  }

  @Test
  void myPublicationsAreSearchedBeyondTheFirstPage() throws Exception {
    Cookie session = login();
    insertPublication(UUID.fromString("00000000-0000-4000-8000-0000000a0011"), "하네스 100% 추천", "ACTIVE", "2026-01-01T00:00:00Z");
    insertPublication(UUID.fromString("00000000-0000-4000-8000-0000000a0012"), "하네스 1000원", "ACTIVE", "2026-01-02T00:00:00Z");
    insertPublication(UUID.fromString("00000000-0000-4000-8000-0000000a0013"), "다른 글", "ACTIVE", "2026-01-03T00:00:00Z");

    mockMvc
        .perform(get("/api/v1/publications/mine").cookie(session).param("limit", "1").param("query", "100%"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items.length()").value(1))
        .andExpect(jsonPath("$.items[0].title").value("하네스 100% 추천"))
        .andExpect(jsonPath("$.nextCursor").isEmpty());
    mockMvc
        .perform(get("/api/v1/publications/mine").cookie(session).param("query", "본문").param("searchField", "TITLE"))
        .andExpect(jsonPath("$.items.length()").value(0));
  }

  @Test
  void myPublicationsRejectABadCursorOrPageSize() throws Exception {
    Cookie session = login();
    mockMvc
        .perform(get("/api/v1/publications/mine").cookie(session).param("cursor", "not-a-cursor"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_PAGE_REQUEST"));
    mockMvc
        .perform(get("/api/v1/publications/mine").cookie(session).param("limit", "0"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_PAGE_REQUEST"));
    mockMvc
        .perform(get("/api/v1/publications/mine").cookie(session).param("limit", "101"))
        .andExpect(status().isBadRequest());
  }

  private void insertPublication(UUID id, String title, String lifecycle, String createdAt) {
    OffsetDateTime timestamp = OffsetDateTime.parse(createdAt);
    jdbc.update(
        "INSERT INTO publication (id, author_member_id, type, title, body, "
            + "lifecycle, created_at, updated_at, version) VALUES (?, ?, 'FREE_BOARD', ?, ?, ?, ?, ?, 0)",
        id,
        MEMBER_ID,
        title,
        title + " 본문",
        lifecycle,
        timestamp,
        timestamp);
  }

  private void insertReactions(UUID publicationId, int count) {
    for (int index = 0; index < count; index++) {
      UUID memberId = UUID.randomUUID();
      jdbc.update(
          "INSERT INTO member_account (id, email, nickname) VALUES (?, ?, ?)",
          memberId,
          "popular-" + memberId + "@townpet.local",
          "popular" + index + memberId.toString().substring(0, 6));
      jdbc.update(
          "INSERT INTO engagement_reaction (id, publication_id, author_member_id, type, created_at) "
              + "VALUES (?, ?, ?, 'LIKE', CURRENT_TIMESTAMP)",
          UUID.randomUUID(),
          publicationId,
          memberId);
    }
  }

  private void insertPublicationWithAnimal(
      UUID id, String title, String animalInterestCode, String createdAt) {
    OffsetDateTime timestamp = OffsetDateTime.parse(createdAt);
    jdbc.update(
        "INSERT INTO publication (id, author_member_id, type, animal_interest_code, title, body, "
            + "lifecycle, created_at, updated_at, version) VALUES (?, ?, 'FREE_BOARD', ?, ?, ?, 'ACTIVE', ?, ?, 0)",
        id,
        MEMBER_ID,
        animalInterestCode,
        title,
        title + " 본문",
        timestamp,
        timestamp);
  }

  private Cookie login() throws Exception {
    return login("demo-member-1@townpet.local");
  }

  private Cookie login(String email) throws Exception {
    MvcResult login =
        mockMvc
            .perform(
                post("/api/v1/auth/sessions")
                    .with(csrf())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(
                        "{\"email\":\"" + email + "\"," + "\"password\":\"townpet-demo-123!\"}"))
            .andExpect(status().isCreated())
            .andReturn();
    return Objects.requireNonNull(login.getResponse().getCookie("SESSION"));
  }
}
