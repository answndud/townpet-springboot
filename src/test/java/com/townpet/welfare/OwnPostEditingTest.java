package com.townpet.welfare;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.townpet.support.PostgresSpringTest;
import com.townpet.support.SentNotifications;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** Authors change their own posts; people who joined hear about a new time or place. */
@PostgresSpringTest
class OwnPostEditingTest {
  private static final String LATER = "2099-05-01T05:00:00Z";
  private static final String EVEN_LATER = "2099-05-02T05:00:00Z";

  @Autowired MockMvc mockMvc;
  @Autowired JdbcTemplate jdbc;

  private UUID author;
  private UUID guest;

  @BeforeEach
  void members() {
    author = member();
    guest = member();
  }

  @Test
  void aMovedGatheringTellsOnlyItsParticipants() throws Exception {
    String id = create("/api/v1/gatherings", gathering(LATER, "공원", ""));
    String path = "/api/v1/gatherings/" + id;
    send(guest, post(path + "/participants"), "{}").andExpect(status().isOk());

    send(guest, put(path), gathering(LATER, "공원", ",\"version\":0")).andExpect(status().isForbidden());
    send(author, put(path), gathering(LATER, "공원", ",\"version\":0").replace("제목", "새 제목"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.title").value("새 제목"));
    assertThat(SentNotifications.of(jdbc, "/gatherings/" + id)).doesNotContain(email(guest) + " GATHERING");

    send(author, put(path), gathering(EVEN_LATER, "공원", ",\"version\":0")).andExpect(status().isConflict());
    send(author, put(path), gathering(EVEN_LATER, "공원", ",\"version\":1")).andExpect(status().isOk());
    assertThat(SentNotifications.of(jdbc, "/gatherings/" + id)).contains(email(guest) + " GATHERING");
  }

  @Test
  void aCapacityBelowTheTakenPlacesIsRefusedWithTheirNumber() throws Exception {
    String gathering = "/api/v1/gatherings/" + create("/api/v1/gatherings", gathering(LATER, "공원", ""));
    for (UUID person : java.util.List.of(guest, member(), member())) {
      send(person, post(gathering + "/participants"), "{}").andExpect(status().isOk());
    }
    String fewer = ",\"version\":0";
    send(author, put(gathering), gathering(LATER, "공원", fewer).replace("\"capacity\":4", "\"capacity\":2"))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("CAPACITY_TAKEN"))
        .andExpect(jsonPath("$.taken").value(3));

    String id = create("/api/v1/volunteer", volunteer("보호소", ""));
    for (UUID person : java.util.List.of(guest, member())) {
      jdbc.update(
          "INSERT INTO volunteer_application (id, opportunity_id, applicant_member_id, message, status)"
              + " VALUES (gen_random_uuid(), ?::uuid, ?, '갈게요', 'ACCEPTED')",
          id,
          person);
    }
    send(author, put("/api/v1/volunteer/" + id), volunteer("보호소", fewer).replace("\"capacity\":4", "\"capacity\":1"))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.taken").value(2));
  }

  @Test
  void aPlanCannotStartInThePastButAnExpiredCareRequestMovesForward() throws Exception {
    String past = "2020-05-01T05:00:00Z";
    send(author, post("/api/v1/gatherings"), gathering(past, "공원", "")).andExpect(status().isBadRequest());
    send(author, post("/api/v1/volunteer"), volunteer("보호소", "").replace(LATER, past)).andExpect(status().isBadRequest());
    send(author, post("/api/v1/care/requests"), care("집", "").replace(LATER, past)).andExpect(status().isBadRequest());

    String id = create("/api/v1/care/requests", care("집", ""));
    jdbc.update("UPDATE care_request SET starts_at = '2020-05-01' WHERE id = ?::uuid", id);
    send(author, put("/api/v1/care/requests/" + id), care("집", ",\"version\":0"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.startsAt").value(LATER));
  }

  @Test
  void aMovedCareRequestTellsItsApplicants() throws Exception {
    String id = create("/api/v1/care/requests", care("공원", ""));
    send(guest, post("/api/v1/care/requests/" + id + "/applications"), "{\"message\":\"할게요\"}")
        .andExpect(status().isCreated());
    send(guest, put("/api/v1/care/requests/" + id), care("역 앞", ",\"version\":0")).andExpect(status().isForbidden());
    send(author, put("/api/v1/care/requests/" + id), care("역 앞", ",\"version\":0"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.location").value("역 앞"));
    assertThat(SentNotifications.of(jdbc, "/care/" + id)).contains(email(guest) + " CARE");
  }

  @Test
  void aVolunteerPostIsMovedAndThenClosed() throws Exception {
    String id = create("/api/v1/volunteer", volunteer("보호소", ""));
    String path = "/api/v1/volunteer/" + id;
    send(guest, post(path + "/applications"), "{\"message\":\"갈게요\"}").andExpect(status().isCreated());
    send(guest, patch(path + "/close"), "{\"version\":0}").andExpect(status().isForbidden());
    send(author, put(path), volunteer("새 보호소", ",\"version\":0"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.location").value("새 보호소"));
    send(author, patch(path + "/close"), "{\"version\":1}")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("CLOSED"));
    assertThat(SentNotifications.of(jdbc, "/volunteer/" + id))
        .filteredOn((email(guest) + " VOLUNTEER")::equals)
        .hasSize(2);
    send(author, get(path + "/applications"), "").andExpect(jsonPath("$[0].message").value("갈게요"));
  }

  @Test
  void onlyThePublisherReadsAndAnswersApplications() throws Exception {
    String id = create("/api/v1/volunteer", volunteer("보호소", "").replace("\"capacity\":4", "\"capacity\":1"));
    String path = "/api/v1/volunteer/" + id;
    send(guest, post(path + "/applications"), "{\"message\":\"갈게요\"}").andExpect(status().isCreated());
    send(author, get(path), "").andExpect(jsonPath("$.status").value("OPEN"));
    send(guest, get(path + "/applications"), "").andExpect(status().isForbidden());
    String application =
        JsonPath.read(
            send(author, get(path + "/applications"), "")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].message").value("갈게요"))
                .andReturn()
                .getResponse()
                .getContentAsString(),
            "$[0].id");
    String decision = path + "/applications/" + application;
    send(guest, patch(decision), "{\"status\":\"ACCEPTED\"}").andExpect(status().isForbidden());
    send(author, patch(decision), "{\"status\":\"DECLINED\"}").andExpect(status().isOk());
    send(author, patch(decision), "{\"status\":\"ACCEPTED\"}").andExpect(status().isConflict());
    send(author, get(path), "").andExpect(jsonPath("$.status").value("OPEN"));
    send(member(), post(path + "/applications"), "{\"message\":\"저요\"}").andExpect(status().isCreated());
  }

  @Test
  void onlyAcceptedPeopleTakeAPlaceAndAnAcceptanceIsTakenBack() throws Exception {
    String path =
        "/api/v1/volunteer/"
            + create("/api/v1/volunteer", volunteer("보호소", "").replace("\"capacity\":4", "\"capacity\":1"));
    send(guest, post(path + "/applications"), "{\"message\":\"첫째\"}").andExpect(status().isCreated());
    send(member(), post(path + "/applications"), "{\"message\":\"둘째\"}").andExpect(status().isCreated());
    String found =
        send(author, get(path + "/applications"), "").andReturn().getResponse().getContentAsString();
    String first = path + "/applications/" + JsonPath.read(found, "$[0].id");
    String second = path + "/applications/" + JsonPath.read(found, "$[1].id");

    send(author, patch(first), "{\"status\":\"ACCEPTED\"}").andExpect(status().isOk());
    send(author, get(path), "").andExpect(jsonPath("$.status").value("FULL"));
    send(author, patch(second), "{\"status\":\"ACCEPTED\"}").andExpect(status().isConflict());

    send(author, patch(first), "{\"status\":\"DECLINED\"}").andExpect(status().isOk());
    assertThat(SentNotifications.titles(jdbc, email(guest), path.substring("/api/v1".length())))
        .containsExactly("봉사 신청이 수락되었습니다", "봉사 수락이 취소되었습니다");
    send(author, get(path), "").andExpect(jsonPath("$.status").value("OPEN"));
    send(author, patch(second), "{\"status\":\"ACCEPTED\"}").andExpect(status().isOk());
  }

  @Test
  void anUnansweredApplicationIsTakenBackAndSentAgain() throws Exception {
    String volunteer =
        "/api/v1/volunteer/"
            + create("/api/v1/volunteer", volunteer("보호소", "").replace("\"capacity\":4", "\"capacity\":1"));
    String care = "/api/v1/care/requests/" + create("/api/v1/care/requests", care("공원", ""));
    for (String path : java.util.List.of(volunteer, care)) {
      String own = path + "/applications/me";
      send(guest, get(own), "").andExpect(status().isNoContent());
      send(guest, post(path + "/applications"), "{\"message\":\"처음\"}").andExpect(status().isCreated());
      send(guest, post(path + "/applications"), "{\"message\":\"또\"}").andExpect(status().isConflict());
      send(guest, delete(own), "{}").andExpect(status().isNoContent());
      send(guest, delete(own), "{}").andExpect(status().isConflict());
      send(guest, get(own), "").andExpect(jsonPath("$.status").value("WITHDRAWN"));
      send(author, get(path), "").andExpect(jsonPath("$.status").value("OPEN"));
      send(guest, post(path + "/applications"), "{\"message\":\"다시\"}").andExpect(status().isCreated());
      send(guest, get(own), "")
          .andExpect(jsonPath("$.status").value("PENDING"))
          .andExpect(jsonPath("$.message").value("다시"));
    }
    String answered =
        JsonPath.read(
            send(author, get(volunteer + "/applications"), "").andReturn().getResponse().getContentAsString(),
            "$[0].id");
    send(author, patch(volunteer + "/applications/" + answered), "{\"status\":\"ACCEPTED\"}")
        .andExpect(status().isOk());
    send(guest, delete(volunteer + "/applications/me"), "{}").andExpect(status().isNoContent());
    send(author, get(volunteer), "").andExpect(jsonPath("$.status").value("OPEN"));
  }

  @Test
  void theHostRemovesAParticipantForGood() throws Exception {
    String id = create("/api/v1/gatherings", gathering(LATER, "공원", ""));
    String participants = "/api/v1/gatherings/" + id + "/participants";
    send(guest, post(participants), "{}").andExpect(status().isOk());
    send(guest, delete(participants + "/" + guest), "{}").andExpect(status().isForbidden());
    send(author, delete(participants + "/" + guest), "{}")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.participantCount").value(0));
    send(guest, post(participants), "{}")
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("REMOVED_FROM_GATHERING"));
    assertThat(SentNotifications.of(jdbc, "/gatherings/" + id)).contains(email(guest) + " GATHERING");
  }

  @Test
  void aMemberFindsWhatTheyWroteAndJoined() throws Exception {
    String gathering = create("/api/v1/gatherings", gathering(LATER, "공원", ""));
    create("/api/v1/adoptions", adoption("입양", ""));
    create("/api/v1/hospital-reviews", review(4, ""));
    send(guest, post("/api/v1/gatherings/" + gathering + "/participants"), "{}").andExpect(status().isOk());

    String first =
        send(author, get("/api/v1/members/me/activity?limit=2"), "")
            .andExpect(jsonPath("$.items[0].kind").value("HOSPITAL_REVIEW"))
            .andExpect(jsonPath("$.items[1].kind").value("ADOPTION"))
            .andReturn()
            .getResponse()
            .getContentAsString();
    send(author, get("/api/v1/members/me/activity?limit=2&cursor=" + JsonPath.read(first, "$.nextCursor")), "")
        .andExpect(jsonPath("$.items.length()").value(1))
        .andExpect(jsonPath("$.items[0].targetPath").value("/gatherings/" + gathering));
    send(guest, get("/api/v1/members/me/activity"), "").andExpect(jsonPath("$.items").isEmpty());
    send(guest, get("/api/v1/members/me/activity?joined=true"), "")
        .andExpect(jsonPath("$.items[0].status").value("JOINED"));
    jdbc.update("UPDATE gathering SET starts_at = now() - interval '1 day' WHERE id = ?::uuid", gathering);
    send(guest, get("/api/v1/members/me/activity?joined=true"), "")
        .andExpect(jsonPath("$.items[0].status").value("ENDED"));

    send(guest, get("/api/v1/gatherings/" + gathering + "/participants"), "").andExpect(status().isForbidden());
    send(author, get("/api/v1/gatherings/" + gathering + "/participants"), "")
        .andExpect(jsonPath("$[0].memberId").value(guest.toString()));
  }

  @Test
  void aProfileShowsTradesAdoptionsAndGatheringsUnlessPostsArePrivate() throws Exception {
    String adoption = create("/api/v1/adoptions", adoption("입양", ""));
    create("/api/v1/hospital-reviews", review(4, ""));
    String path = "/api/v1/members/" + author + "/activity";
    send(guest, get(path), "")
        .andExpect(jsonPath("$.length()").value(1))
        .andExpect(jsonPath("$[0].targetPath").value("/adoptions/" + adoption));
    send(guest, get("/api/v1/adoptions/" + adoption), "")
        .andExpect(jsonPath("$.authorNickname").value(nickname(author)));
    jdbc.update("INSERT INTO member_profile (member_id, show_public_posts) VALUES (?, false)", author);
    send(guest, get(path), "").andExpect(jsonPath("$").isEmpty());
  }

  private String nickname(UUID member) {
    return jdbc.queryForObject("SELECT nickname FROM member_account WHERE id = ?", String.class, member);
  }

  @Test
  void anAdoptionPostIsEditedAndFinished() throws Exception {
    String id = create("/api/v1/adoptions", adoption("제목", ""));
    String path = "/api/v1/adoptions/" + id;
    send(guest, put(path), adoption("바꿈", ",\"version\":0")).andExpect(status().isForbidden());
    String town = ",\"neighborhoodId\":\"00000000-0000-4000-8000-000000000101\"";
    send(author, put(path), adoption("바꿈", ",\"version\":0" + town.replace("0101", "9999")))
        .andExpect(status().isBadRequest());
    send(author, put(path), adoption("바꿈", ",\"version\":0" + town))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.title").value("바꿈"))
        .andExpect(jsonPath("$.neighborhoodId").value("00000000-0000-4000-8000-000000000101"));
    send(guest, patch(path + "/status"), "{\"status\":\"ADOPTED\",\"version\":1}").andExpect(status().isForbidden());
    send(author, patch(path + "/status"), "{\"status\":\"ADOPTED\",\"version\":1}")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("ADOPTED"));
  }

  @Test
  void aHospitalReviewIsEditedAndDeleted() throws Exception {
    String id = create("/api/v1/hospital-reviews", review(3, ""));
    String path = "/api/v1/hospital-reviews/" + id;
    mockMvc.perform(get("/hospital-reviews/" + id)).andExpect(status().isOk());
    send(author, get("/api/v1/members/me/activity?limit=1"), "")
        .andExpect(jsonPath("$.items[0].targetPath").value("/hospital-reviews/" + id));
    send(guest, put(path), review(5, ",\"version\":0")).andExpect(status().isForbidden());
    send(author, put(path), review(5, ",\"version\":0"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.rating").value(5));
    send(guest, delete(path), "{}").andExpect(status().isForbidden());
    send(author, delete(path), "{}").andExpect(status().isNoContent());
    mockMvc.perform(get(path)).andExpect(status().isNotFound());
  }

  @Test
  void aLostAnimalPostKeepsItsPlaceUnlessANewOneIsGiven() throws Exception {
    String id =
        create(
            "/api/v1/lost-found/alerts",
            "{\"kind\":\"LOST\",\"title\":\"제목\",\"description\":\"설명\",\"lastSeenAt\":\"2026-01-01T00:00:00Z\",\"latitude\":37.55,\"longitude\":126.91}");
    String path = "/api/v1/lost-found/alerts/" + id;
    String edit = "{\"title\":\"바꿈\",\"description\":\"설명\",\"lastSeenAt\":\"2026-01-02T00:00:00Z\",\"version\":0%s}";
    send(guest, put(path), edit.formatted("")).andExpect(status().isForbidden());
    send(author, put(path), edit.formatted(""))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.title").value("바꿈"))
        .andExpect(jsonPath("$.approximateLocation.latitude").value(37.55));
    send(author, put(path), edit.formatted(",\"latitude\":37.5,\"longitude\":127.0")).andExpect(status().isConflict());
  }

  private static String gathering(String startsAt, String location, String more) {
    return "{\"title\":\"제목\",\"description\":\"설명\",\"location\":\"" + location + "\",\"startsAt\":\"" + startsAt + "\",\"capacity\":4" + more + "}";
  }

  private static String care(String location, String more) {
    return "{\"title\":\"제목\",\"description\":\"설명\",\"location\":\"" + location + "\",\"startsAt\":\"" + LATER + "\",\"endsAt\":\"" + EVEN_LATER + "\"" + more + "}";
  }

  private static String volunteer(String location, String more) {
    return "{\"title\":\"제목\",\"description\":\"설명\",\"organization\":\"단체\",\"location\":\"" + location + "\",\"startsAt\":\"" + LATER + "\",\"capacity\":4" + more + "}";
  }

  private static String adoption(String title, String more) {
    return "{\"title\":\"" + title + "\",\"description\":\"설명\",\"species\":\"DOG\"" + more + "}";
  }

  private static String review(int rating, String more) {
    return "{\"hospitalName\":\"병원\",\"address\":\"주소\",\"rating\":" + rating + ",\"body\":\"본문\"" + more + "}";
  }

  private String create(String path, String body) throws Exception {
    return JsonPath.read(
        send(author, post(path), body)
            .andExpect(status().isCreated())
            .andReturn()
            .getResponse()
            .getContentAsString(),
        "$.id");
  }

  private ResultActions send(UUID member, MockHttpServletRequestBuilder request, String body)
      throws Exception {
    return mockMvc.perform(
        request
            .with(user(member.toString()).roles("MEMBER"))
            .with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content(body));
  }

  private UUID member() {
    UUID id = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO member_account (id, email, nickname) VALUES (?, ?, ?)",
        id,
        email(id),
        "edit-" + id.toString().substring(0, 8));
    jdbc.update(
        "INSERT INTO identity_credential (id, member_id, email, password_hash) VALUES (?, ?, ?, 'x')",
        UUID.randomUUID(),
        id,
        email(id));
    return id;
  }

  private static String email(UUID member) {
    return member + "@example.com";
  }
}
