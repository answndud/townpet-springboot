package com.townpet.lostfound;

import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.townpet.support.PostgresSpringTest;
import jakarta.servlet.http.Cookie;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@PostgresSpringTest
class LostFoundAlertControllerTest {
  @Autowired MockMvc mockMvc;
  @Autowired JdbcTemplate jdbc;

  @Test
  void memberCreatesAlertAndAnonymousReaderSeesOnlyApproximateLocation() throws Exception {
    Cookie member = login("demo-member-1@townpet.local");
    MvcResult created =
        mockMvc
            .perform(
                post("/api/v1/lost-found/alerts")
                    .cookie(member)
                    .with(csrf())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(
                        "{\"kind\":\"LOST\",\"title\":\"Mango missing\","
                            + "\"description\":\"Blue collar near the park\","
                            + "\"lastSeenAt\":\"2026-08-11T09:00:00Z\","
                            + "\"latitude\":37.5513,\"longitude\":126.9121}"))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.status").value("ACTIVE"))
            .andExpect(jsonPath("$.approximateLocation.latitude").value(37.5525))
            .andReturn();
    String id =
        new com.fasterxml.jackson.databind.ObjectMapper()
            .readTree(created.getResponse().getContentAsString())
            .path("id")
            .asText();

    mockMvc
        .perform(get("/api/v1/lost-found/alerts/{id}", id))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.kind").value("LOST"))
        .andExpect(jsonPath("$.reporterNickname").isNotEmpty())
        .andExpect(jsonPath("$.approximateLocation.longitude").value(126.9125));

    mockMvc
        .perform(get("/api/v1/lost-found/alerts").param("kind", "LOST").param("limit", "1"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items[0].id").value(id))
        .andExpect(jsonPath("$.items[0].status").value("ACTIVE"));

    mockMvc
        .perform(
            get("/api/v1/lost-found/alerts")
                .param("latitude", "37.55")
                .param("longitude", "126.91")
                .param("radiusMeters", "1000"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items[0].id").value(id));
    mockMvc
        .perform(get("/api/v1/lost-found/alerts").param("latitude", "37.55"))
        .andExpect(status().isBadRequest());

    mockMvc
        .perform(
            patch("/api/v1/lost-found/alerts/{id}/status", id)
                .cookie(member)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\":\"RESOLVED\",\"resolutionOutcome\":\"Reunited\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("RESOLVED"))
        .andExpect(jsonPath("$.resolutionOutcome").value("Reunited"));

    mockMvc
        .perform(
            patch("/api/v1/lost-found/alerts/{id}/status", id)
                .cookie(login("demo-member-2@townpet.local"))
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\":\"CLOSED\",\"closeReason\":\"duplicate\"}"))
        .andExpect(status().isForbidden());

    mockMvc
        .perform(
            patch("/api/v1/lost-found/alerts/{id}/status", id)
                .cookie(member)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\":\"ACTIVE\",\"reopenReason\":\"new sighting\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("ACTIVE"));
    org.assertj.core.api.Assertions.assertThat(
            jdbc.queryForObject(
                "SELECT COUNT(*) FROM lost_found_alert_status_history WHERE alert_id = ?",
                Integer.class,
                UUID.fromString(id)))
        .isEqualTo(2);
  }

  @Test
  void aNeighborhoodAloneIsFoundNearbyButGivesNoPoint() throws Exception {
    Cookie member = login("demo-member-1@townpet.local");
    String mapo = neighborhood("서울 마포구");
    String busan = neighborhood("부산 해운대구");
    String place = ",\"neighborhoodId\":\"" + mapo + "\"";
    MvcResult created =
        write(member, post("/api/v1/lost-found/alerts"), place)
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.neighborhoodName").value("서울 마포구"))
            .andExpect(jsonPath("$.approximateLocation").doesNotExist())
            .andReturn();
    String id =
        com.jayway.jsonpath.JsonPath.read(created.getResponse().getContentAsString(), "$.id");

    // Seodaemun is the next district, Busan is at the other end of the country.
    near(mapo, 1000).andExpect(jsonPath("$.items[*].id").value(hasItem(id)));
    near(neighborhood("서울 서대문구"), 10000)
        .andExpect(jsonPath("$.items[*].id").value(hasItem(id)));
    near(busan, 50000).andExpect(jsonPath("$.items").isEmpty());

    String path = "/api/v1/lost-found/alerts/" + id;
    write(member, put(path), ",\"version\":0")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.neighborhoodName").value("서울 마포구"));
    write(member, put(path), place + ",\"latitude\":37.5513,\"longitude\":126.9121,\"version\":1")
        .andExpect(jsonPath("$.approximateLocation.latitude").value(37.5525));
    near(mapo, 5000).andExpect(jsonPath("$.items[*].id").value(hasItem(id)));
    // The old point must not survive a move to a place that is only named.
    write(member, put(path), ",\"version\":2,\"neighborhoodId\":\"" + busan + "\"")
        .andExpect(jsonPath("$.approximateLocation").doesNotExist());
    near(mapo, 5000).andExpect(jsonPath("$.items[*].id").value(not(hasItem(id))));

    for (String wrong :
        List.of("", ",\"latitude\":37.5", ",\"neighborhoodId\":\"" + UUID.randomUUID() + "\""))
      write(member, post("/api/v1/lost-found/alerts"), wrong).andExpect(status().isBadRequest());
  }

  @Test
  void everyNeighborhoodHasAMiddleInKorea() {
    org.assertj.core.api.Assertions.assertThat(
            jdbc.queryForList(
                "SELECT name FROM neighborhood WHERE latitude IS NULL"
                    + " OR latitude NOT BETWEEN 33 AND 39 OR longitude NOT BETWEEN 124 AND 132",
                String.class))
        .isEmpty();
  }

  private String neighborhood(String name) {
    return Objects.requireNonNull(
        jdbc.queryForObject("SELECT id::text FROM neighborhood WHERE name = ?", String.class, name));
  }

  private ResultActions near(String neighborhoodId, int radiusMeters) throws Exception {
    return mockMvc
        .perform(
            get("/api/v1/lost-found/alerts")
                .param("neighborhoodId", neighborhoodId)
                .param("radiusMeters", String.valueOf(radiusMeters)))
        .andExpect(status().isOk());
  }

  private ResultActions write(Cookie member, MockHttpServletRequestBuilder request, String fields)
      throws Exception {
    return mockMvc.perform(
        request
            .cookie(member)
            .with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content(
                "{\"kind\":\"LOST\",\"title\":\"보리를 찾습니다\",\"description\":\"갈색 푸들\","
                    + "\"lastSeenAt\":\"2026-08-11T09:00:00Z\""
                    + fields
                    + "}"));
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
}
