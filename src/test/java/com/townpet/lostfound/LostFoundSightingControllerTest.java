package com.townpet.lostfound;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.townpet.support.PostgresSpringTest;
import com.townpet.support.SentNotifications;
import jakarta.servlet.http.Cookie;
import java.util.Objects;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

@PostgresSpringTest
class LostFoundSightingControllerTest {
  @Autowired MockMvc mockMvc;
  @Autowired org.springframework.jdbc.core.JdbcTemplate jdbc;

  @Test
  void activeAlertAcceptsSightingAndClosedAlertRejectsIt() throws Exception {
    Cookie member = login("demo-member-1@townpet.local");
    String alertId = createAlert(member);

    MvcResult sighting =
        mockMvc
            .perform(
                post("/api/v1/lost-found/alerts/{alertId}/sightings", alertId)
                    .cookie(login("demo-member-2@townpet.local"))
                    .with(csrf())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(
                        "{\"seenAt\":\"2026-08-11T10:00:00Z\","
                            + "\"description\":\"Seen by the playground\","
                            + "\"latitude\":37.551,\"longitude\":126.912,"
                            + "\"exactLatitude\":37.5512,\"exactLongitude\":126.9123}"))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.alertId").value(alertId))
            .andExpect(jsonPath("$.approximateLocation.latitude").value(37.55))
            .andExpect(jsonPath("$.approximateLocation.longitude").value(126.9125))
            .andReturn();

    String sightingId =
        new com.fasterxml.jackson.databind.ObjectMapper()
            .readTree(sighting.getResponse().getContentAsString())
            .path("id")
            .asText();

    mockMvc
        .perform(
            get("/api/v1/lost-found/sightings/{sightingId}/exact-location", sightingId)
                .cookie(member))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.latitude").value(37.5512));

    mockMvc
        .perform(
            get("/api/v1/lost-found/sightings/{sightingId}/exact-location", sightingId)
                .cookie(login("demo-member-3@townpet.local")))
        .andExpect(status().isNotFound());

    mockMvc
        .perform(get("/api/v1/lost-found/alerts/{alertId}/sightings", alertId).param("limit", "5"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].id").value(sightingId))
        .andExpect(jsonPath("$[0].approximateLocation.latitude").value(37.55));
    mockMvc
        .perform(
            patch("/api/v1/lost-found/alerts/{alertId}/status", alertId)
                .cookie(member)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\":\"CLOSED\",\"closeReason\":\"reunited\"}"))
        .andExpect(status().isOk());

    mockMvc
        .perform(
            post("/api/v1/lost-found/alerts/{alertId}/sightings", alertId)
                .cookie(login("demo-member-3@townpet.local"))
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "{\"seenAt\":\"2026-08-11T11:00:00Z\","
                        + "\"description\":\"Late sighting\","
                        + "\"latitude\":37.552,\"longitude\":126.913}"))
        .andExpect(status().isConflict());
  }

  @Test
  void sightingWithoutExactCoordinatesIsStoredAsPublicApproximate() throws Exception {
    Cookie owner = login("demo-member-1@townpet.local");
    String alertId = createAlert(owner);

    MvcResult sighting =
        mockMvc
            .perform(
                post("/api/v1/lost-found/alerts/{alertId}/sightings", alertId)
                    .cookie(login("demo-member-2@townpet.local"))
                    .with(csrf())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(
                        "{\"seenAt\":\"2026-08-11T10:00:00Z\","
                            + "\"description\":\"Seen by the station\","
                            + "\"latitude\":37.5513,\"longitude\":126.9121}"))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.approximateLocation.latitude").value(37.5525))
            .andExpect(jsonPath("$.approximateLocation.longitude").value(126.9125))
            .andReturn();
    String sightingId =
        new com.fasterxml.jackson.databind.ObjectMapper()
            .readTree(sighting.getResponse().getContentAsString())
            .path("id")
            .asText();

    mockMvc
        .perform(get("/api/v1/lost-found/alerts/{alertId}/sightings", alertId))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].id").value(sightingId))
        .andExpect(jsonPath("$[0].approximateLocation.latitude").value(37.5525));
    mockMvc
        .perform(
            get("/api/v1/lost-found/sightings/{sightingId}/exact-location", sightingId)
                .cookie(owner))
        .andExpect(status().isNotFound());
    org.assertj.core.api.Assertions.assertThat(
            jdbc.queryForObject(
                "SELECT visibility FROM lost_found_sighting_report "
                    + "WHERE id = ? AND exact_location IS NULL",
                String.class,
                java.util.UUID.fromString(sightingId)))
        .isEqualTo("PUBLIC_APPROXIMATE");
    org.assertj.core.api.Assertions.assertThat(
            SentNotifications.of(jdbc, "/lost-found/" + alertId))
        .containsExactly("demo-member-1@townpet.local SIGHTING");
  }

  @Test
  void aTimeInTheFutureIsRefusedEverywhere() throws Exception {
    Cookie owner = login("demo-member-1@townpet.local");
    String alertId = createAlert(owner);
    String future = java.time.Instant.now().plusSeconds(3600).toString();
    String alert =
        "{\"kind\":\"LOST\",\"title\":\"제목\",\"description\":\"설명\",\"lastSeenAt\":\""
            + future
            + "\",\"latitude\":37.55,\"longitude\":126.91,\"version\":0}";

    for (var request :
        java.util.List.of(
            post("/api/v1/lost-found/alerts").content(alert),
            put("/api/v1/lost-found/alerts/{alertId}", alertId).content(alert),
            post("/api/v1/lost-found/alerts/{alertId}/sightings", alertId)
                .content(
                    "{\"seenAt\":\""
                        + future
                        + "\",\"description\":\"봤어요\",\"latitude\":37.55,\"longitude\":126.91}"))) {
      mockMvc
          .perform(request.cookie(owner).with(csrf()).contentType(MediaType.APPLICATION_JSON))
          .andExpect(status().isBadRequest())
          .andExpect(jsonPath("$.code").value("SEEN_IN_FUTURE"));
    }
  }

  private String createAlert(Cookie session) throws Exception {
    MvcResult result =
        mockMvc
            .perform(
                post("/api/v1/lost-found/alerts")
                    .cookie(session)
                    .with(csrf())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(
                        "{\"kind\":\"LOST\",\"title\":\"Mango missing\","
                            + "\"description\":\"Near the park\","
                            + "\"lastSeenAt\":\"2026-08-11T09:00:00Z\","
                            + "\"latitude\":37.55,\"longitude\":126.91}"))
            .andExpect(status().isCreated())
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
}
