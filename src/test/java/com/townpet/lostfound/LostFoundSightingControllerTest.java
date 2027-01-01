package com.townpet.lostfound;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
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
  void onlyTheAlertOwnerLearnsMoreThanTheNeighborhood() throws Exception {
    Cookie owner = login("demo-member-1@townpet.local");
    Cookie reporter = login("demo-member-2@townpet.local");
    String alertId = createAlert(owner);
    String mapo =
        jdbc.queryForObject("SELECT id::text FROM neighborhood WHERE name = '서울 마포구'", String.class);
    String place = "\"neighborhoodId\":\"" + mapo + "\"";
    String sighting = "{\"seenAt\":\"2026-08-11T10:00:00Z\",\"description\":\"봤어요\",";
    var create =
        post("/api/v1/lost-found/alerts/{alertId}/sightings", alertId)
            .cookie(reporter)
            .with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content(sighting + place + ",\"exactLatitude\":37.5512,\"exactLongitude\":126.9123}");
    String id =
        com.jayway.jsonpath.JsonPath.read(
            mockMvc
                .perform(create)
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString(),
            "$.id");

    mockMvc
        .perform(get("/api/v1/lost-found/alerts/{alertId}/sightings", alertId))
        .andExpect(jsonPath("$[0].neighborhoodName").value("서울 마포구"))
        .andExpect(jsonPath("$[0].approximateLocation").doesNotExist())
        .andExpect(
            org.springframework.test.web.servlet.result.MockMvcResultMatchers.content()
                .string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("37.55"))));
    String exact = "/api/v1/lost-found/sightings/{id}/exact-location";
    mockMvc.perform(get(exact, id).cookie(reporter)).andExpect(status().isNotFound());
    String all = "/api/v1/lost-found/alerts/{id}/sightings";
    mockMvc
        .perform(get(all, alertId).cookie(owner))
        .andExpect(jsonPath("$[0].exactLocationAvailable").value(true));
    mockMvc
        .perform(get(all, alertId).cookie(reporter))
        .andExpect(jsonPath("$[0].exactLocationAvailable").value(false));
    mockMvc.perform(get(exact, id).cookie(owner)).andExpect(status().isOk());

    // A place chosen again replaces the exact one too.
    mockMvc
        .perform(
            put("/api/v1/lost-found/sightings/{id}", id)
                .cookie(reporter)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(sighting + place + ",\"version\":0}"))
        .andExpect(status().isOk());
    mockMvc.perform(get(exact, id).cookie(owner)).andExpect(status().isNotFound());
  }

  @Test
  void theExactPlaceIsShownOnlyWhileTheAlertIsActive() throws Exception {
    Cookie owner = login("demo-member-1@townpet.local");
    String alertId = createAlert(owner);
    String id = createExactSighting(login("demo-member-2@townpet.local"), alertId);

    setStatus(owner, alertId, "{\"status\":\"CLOSED\",\"closeReason\":\"reunited\"}");
    exactPlace(owner, id).andExpect(status().isNotFound());
    org.assertj.core.api.Assertions.assertThat(views(id)).isZero();

    jdbc.update(
        "UPDATE lost_found_alert SET status = 'ACTIVE' WHERE id = ?",
        java.util.UUID.fromString(alertId));
    exactPlace(owner, id).andExpect(status().isOk());
    org.assertj.core.api.Assertions.assertThat(views(id)).isEqualTo(1);
  }

  @Test
  void theExactPlaceIsNotShownAcrossABlock() throws Exception {
    Cookie owner = login("demo-member-1@townpet.local");
    String id = createExactSighting(login("demo-member-3@townpet.local"), createAlert(owner));
    exactPlace(owner, id).andExpect(status().isOk());

    jdbc.update(
        "INSERT INTO relationship_block (id, blocker_member_id, blocked_member_id, created_at)"
            + " SELECT gen_random_uuid(), reporter.id, owner.id, now() FROM member_account reporter, member_account owner"
            + " WHERE reporter.email = 'demo-member-3@townpet.local'"
            + " AND owner.email = 'demo-member-1@townpet.local'");
    try {
      exactPlace(owner, id).andExpect(status().isNotFound());
      org.assertj.core.api.Assertions.assertThat(views(id)).isEqualTo(1);
    } finally {
      jdbc.update(
          "DELETE FROM relationship_block WHERE blocked_member_id ="
              + " (SELECT id FROM member_account WHERE email = 'demo-member-1@townpet.local')");
    }
  }

  private org.springframework.test.web.servlet.ResultActions exactPlace(Cookie member, String id)
      throws Exception {
    return mockMvc.perform(
        get("/api/v1/lost-found/sightings/{id}/exact-location", id).cookie(member));
  }

  private int views(String id) {
    return java.util.Objects.requireNonNull(
        jdbc.queryForObject(
            "SELECT count(*) FROM lost_found_location_access_audit WHERE sighting_id = ?",
            Integer.class,
            java.util.UUID.fromString(id)));
  }

  private void setStatus(Cookie owner, String alertId, String body) throws Exception {
    mockMvc
        .perform(
            patch("/api/v1/lost-found/alerts/{alertId}/status", alertId)
                .cookie(owner)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
        .andExpect(status().isOk());
  }

  private String createExactSighting(Cookie reporter, String alertId) throws Exception {
    String body =
        mockMvc
            .perform(
                post("/api/v1/lost-found/alerts/{alertId}/sightings", alertId)
                    .cookie(reporter)
                    .with(csrf())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(
                        "{\"seenAt\":\"2026-08-11T10:00:00Z\",\"description\":\"봤어요\","
                            + "\"latitude\":37.551,\"longitude\":126.912,"
                            + "\"exactLatitude\":37.5512,\"exactLongitude\":126.9123}"))
            .andExpect(status().isCreated())
            .andReturn()
            .getResponse()
            .getContentAsString();
    return com.jayway.jsonpath.JsonPath.read(body, "$.id");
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

  @Test
  void theReporterEditsAndRemovesASightingAndAModeratorTakesItDown() throws Exception {
    Cookie owner = login("demo-member-1@townpet.local");
    Cookie reporter = login("demo-member-2@townpet.local");
    String alertId = createAlert(owner);
    String kept = createSighting(reporter, alertId);
    String removed = createSighting(reporter, alertId);
    String list = "/api/v1/lost-found/alerts/" + alertId + "/sightings";
    String edit = "{\"seenAt\":\"2026-08-11T10:30:00Z\",\"description\":\"고친 제보\",\"version\":0}";
    var put =
        put("/api/v1/lost-found/sightings/{id}", kept)
            .contentType(MediaType.APPLICATION_JSON)
            .content(edit)
            .with(csrf());

    mockMvc.perform(put.cookie(owner)).andExpect(status().isForbidden());
    mockMvc
        .perform(
            put("/api/v1/lost-found/sightings/{id}", kept)
                .contentType(MediaType.APPLICATION_JSON)
                .content(edit)
                .with(csrf())
                .cookie(reporter))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.description").value("고친 제보"))
        .andExpect(jsonPath("$.reporterNickname").isNotEmpty())
        .andExpect(jsonPath("$.version").value(1));
    String exact = "/api/v1/lost-found/sightings/{id}/exact-location";
    mockMvc.perform(get(exact, kept).cookie(owner)).andExpect(status().isOk());
    mockMvc.perform(get(exact, removed).cookie(owner)).andExpect(status().isOk());

    mockMvc
        .perform(delete("/api/v1/lost-found/sightings/{id}", removed).cookie(owner).with(csrf()))
        .andExpect(status().isForbidden());
    mockMvc
        .perform(delete("/api/v1/lost-found/sightings/{id}", removed).cookie(reporter).with(csrf()))
        .andExpect(status().isNoContent());
    mockMvc.perform(get(exact, removed).cookie(owner)).andExpect(status().isNotFound());
    mockMvc.perform(get(list)).andExpect(jsonPath("$[*].id").value(kept));

    mockMvc
        .perform(
            post("/api/v1/trust-reports")
                .cookie(owner)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "{\"targetType\":\"SIGHTING\",\"targetId\":\"" + kept + "\",\"reason\":\"SPAM\"}"))
        .andExpect(status().isCreated());
    Cookie moderator =
        com.townpet.identity.MfaTestSupport.completeEnrollment(
            mockMvc, login("demo-moderator@townpet.local"));
    String report =
        jdbc.queryForObject(
            "SELECT id::text FROM trust_report WHERE target_id = ?",
            String.class,
            java.util.UUID.fromString(kept));
    mockMvc
        .perform(get("/api/admin/reports/{id}", report).cookie(moderator))
        .andExpect(jsonPath("$.target.path").value("/lost-found/" + alertId + "#sighting-" + kept));
    mockMvc
        .perform(
            patch("/api/admin/moderation/content/SIGHTING/{id}/visibility", kept)
                .cookie(moderator)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"visible\":false,\"reason\":\"허위 제보\"}"))
        .andExpect(status().isOk());
    mockMvc.perform(get(list)).andExpect(jsonPath("$").isEmpty());
    mockMvc.perform(get(exact, kept).cookie(owner)).andExpect(status().isNotFound());
  }

  private String createSighting(Cookie session, String alertId) throws Exception {
    MvcResult result =
        mockMvc
            .perform(
                post("/api/v1/lost-found/alerts/{alertId}/sightings", alertId)
                    .cookie(session)
                    .with(csrf())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(
                        "{\"seenAt\":\"2026-08-11T10:00:00Z\",\"description\":\"봤어요\","
                            + "\"latitude\":37.551,\"longitude\":126.912,"
                            + "\"exactLatitude\":37.5512,\"exactLongitude\":126.9123}"))
            .andExpect(status().isCreated())
            .andReturn();
    return new com.fasterxml.jackson.databind.ObjectMapper()
        .readTree(result.getResponse().getContentAsString())
        .path("id")
        .asText();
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
