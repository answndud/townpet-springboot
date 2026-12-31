package com.townpet.catalog;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.townpet.identity.MfaTestSupport;
import com.townpet.support.PostgresSpringTest;
import jakarta.servlet.http.Cookie;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@PostgresSpringTest
class CatalogAdministrationTest {
  private static final String MAPO = "00000000-0000-4000-8000-000000000101";
  private static final String SEONGDONG = "00000000-0000-4000-8000-000000000102";

  @Autowired MockMvc mockMvc;
  @Autowired JdbcTemplate jdbc;

  @Test
  void everyCityAndDistrictCanBeChosenAndTheFirstTwoKeepTheirIds() throws Exception {
    mockMvc
        .perform(get("/api/v1/catalog/neighborhoods"))
        .andExpect(jsonPath("$[0].name").value("강원 강릉시"))
        .andExpect(jsonPath("$[?(@.name == '경남 고성군')].slug").value("gyeongnam-goseonggun"))
        .andExpect(jsonPath("$[?(@.name == '강원 고성군')].slug").value("gangwon-goseonggun"))
        .andExpect(jsonPath("$[?(@.name == '인천 검단구')]").isNotEmpty())
        .andExpect(jsonPath("$[?(@.name == '서울 마포구')].id").value(MAPO))
        .andExpect(jsonPath("$[?(@.name == '서울 성동구')].id").value(SEONGDONG));
  }

  @Test
  void whatAModeratorAddsAndChangesIsWhatReadersSee() throws Exception {
    Cookie moderator = moderator();
    admin(moderator, post("/api/admin/breeds"), breed("\"code\":\"poodle\",", "푸들"))
        .andExpect(status().isCreated());
    admin(moderator, post("/api/admin/breeds"), breed("\"code\":\"poodle\",", "푸들"))
        .andExpect(status().isConflict());
    admin(moderator, put("/api/admin/breeds/poodle"), breed("", "토이 푸들"))
        .andExpect(status().isOk());
    mockMvc
        .perform(get("/api/v1/catalog/breeds/poodle"))
        .andExpect(jsonPath("$.name").value("토이 푸들"));

    admin(
            moderator,
            post("/api/admin/neighborhoods"),
            "{\"slug\":\"seoul-jongno\",\"name\":\"종로\"}")
        .andExpect(status().isCreated());
    String town = body(mockMvc.perform(get("/api/v1/catalog/neighborhoods/seoul-jongno")));
    admin(
            moderator,
            put("/api/admin/neighborhoods/" + JsonPath.read(town, "$.id")),
            "{\"name\":\"서울 종로구\"}")
        .andExpect(status().isOk());
    mockMvc
        .perform(get("/api/v1/catalog/neighborhoods/seoul-jongno"))
        .andExpect(jsonPath("$.name").value("서울 종로구"));

    String guide =
        body(
            admin(moderator, post("/api/admin/guides"), guide("처음", "https://example.org/a"))
                .andExpect(status().isCreated()));
    String id = JsonPath.read(guide, "$.id");
    admin(moderator, put("/api/admin/guides/" + id), guide("고침", "javascript:alert(1)"))
        .andExpect(status().isBadRequest());
    admin(moderator, put("/api/admin/guides/" + id), guide("고침", "https://example.org/b"))
        .andExpect(status().isOk());
    mockMvc
        .perform(get("/api/v1/local-resources/" + id))
        .andExpect(jsonPath("$.title").value("고침"));
  }

  @Test
  void aProfileNeedsNoNeighborhoodAndTakesTheAnimalsOfTheBoards() throws Exception {
    UUID member =
        jdbc.queryForObject(
            "SELECT member_id FROM identity_credential WHERE role = 'MEMBER' LIMIT 1", UUID.class);
    onboarding(member, "PARROT")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.pets[0].species").value("PARROT"));
    onboarding(member, "DRAGON").andExpect(status().isBadRequest());
  }

  private ResultActions onboarding(UUID member, String species) throws Exception {
    return mockMvc.perform(
        put("/api/v1/members/me/onboarding")
            .with(user(member.toString()).roles("MEMBER"))
            .with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"pets\":[{\"name\":\"초코\",\"species\":\"" + species + "\"}]}"));
  }

  private Cookie moderator() throws Exception {
    String email =
        jdbc.queryForObject(
            "SELECT email FROM identity_credential WHERE role = 'MODERATOR' LIMIT 1",
            String.class);
    Cookie session =
        mockMvc
            .perform(
                post("/api/v1/auth/sessions")
                    .with(csrf())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(
                        "{\"email\":\"" + email + "\",\"password\":\"townpet-demo-123!\"}"))
            .andReturn()
            .getResponse()
            .getCookie("SESSION");
    return MfaTestSupport.completeEnrollment(mockMvc, session);
  }

  private ResultActions admin(
      Cookie session, MockHttpServletRequestBuilder request, String body)
      throws Exception {
    return mockMvc.perform(
        request
            .cookie(session)
            .with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content(body));
  }

  private static String body(ResultActions result) throws Exception {
    return result.andReturn().getResponse().getContentAsString();
  }

  private static String breed(String code, String name) {
    return "{" + code + "\"species\":\"DOG\",\"name\":\"" + name + "\",\"description\":\"설명\"}";
  }

  private static String guide(String title, String url) {
    return "{\"kind\":\"CARE\",\"title\":\""
        + title
        + "\",\"summary\":\"요약\",\"content\":\"내용\",\"sourceName\":\"출처\",\"sourceUrl\":\""
        + url
        + "\"}";
  }
}
