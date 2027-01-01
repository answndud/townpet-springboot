package com.townpet.care;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.townpet.support.PostgresSpringTest;
import com.townpet.support.SentNotifications;
import jakarta.servlet.http.Cookie;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@PostgresSpringTest
class CareControllerTest {
  private static final Map<String, Cookie> SESSIONS = new HashMap<>();

  @Autowired MockMvc mockMvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired CareAssignmentService assignments;
  @Autowired CareApplicationService applicationService;
  @Autowired PlatformTransactionManager transactions;

  @Test
  void volunteerListIsPublicButCreatingAnOpportunityRequiresMemberAuthentication() throws Exception {
    mockMvc.perform(get("/api/v1/volunteer"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items").isArray());

    mockMvc.perform(
            post("/api/v1/volunteer")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"title\":\"봉사\",\"description\":\"도움\",\"organization\":\"센터\",\"location\":\"마포\",\"startsAt\":\"2030-01-01T10:00:00Z\",\"capacity\":5}"))
        .andExpect(status().isUnauthorized());
  }

  @Test
  void volunteerFailuresReportSpecificCodes() throws Exception {
    Cookie member = login("demo-member-2@townpet.local");
    java.time.Instant start = java.time.Instant.now().plusSeconds(86400);
    MvcResult created = mockMvc.perform(
            post("/api/v1/volunteer")
                .cookie(member)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"title\":\"봉사\",\"description\":\"도움\",\"organization\":\"센터\",\"location\":\"마포\",\"startsAt\":\""
                    + start
                    + "\",\"capacity\":1}"))
        .andExpect(status().isCreated())
        .andReturn();
    String id = new com.fasterxml.jackson.databind.ObjectMapper()
        .readTree(created.getResponse().getContentAsString()).path("id").asText();

    mockMvc.perform(
            post("/api/v1/volunteer/{id}/applications", java.util.UUID.randomUUID())
                .cookie(member)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"message\":\"참여할게요\"}"))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("VOLUNTEER_NOT_FOUND"));
    mockMvc.perform(
            post("/api/v1/volunteer/{id}/applications", id)
                .cookie(member)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"message\":\"참여할게요\"}"))
        .andExpect(status().isCreated());
    mockMvc.perform(
            post("/api/v1/volunteer/{id}/applications", id)
                .cookie(login("demo-member-1@townpet.local"))
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"message\":\"정원 초과\"}"))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("VOLUNTEER_STATE_CONFLICT"));
  }

  @Test
  void cannotApplyToAnExpiredCareRequest() throws Exception {
    Cookie owner = login("demo-member-1@townpet.local");
    Cookie caregiver = login("demo-member-2@townpet.local");
    java.time.Instant ended = java.time.Instant.now().minusSeconds(120);
    MvcResult created = mockMvc.perform(
            post("/api/v1/care/requests")
                .cookie(owner)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"title\":\"지난 요청\",\"description\":\"기간이 끝난 요청\",\"location\":\"마포구\",\"startsAt\":\""
                    + ended.minusSeconds(3600)
                    + "\",\"endsAt\":\""
                    + ended
                    + "\",\"rewardHint\":\"없음\"}"))
        .andExpect(status().isCreated())
        .andReturn();
    String requestId = new com.fasterxml.jackson.databind.ObjectMapper()
        .readTree(created.getResponse().getContentAsString()).path("id").asText();

    mockMvc.perform(
            post("/api/v1/care/requests/{requestId}/applications", requestId)
                .cookie(caregiver)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"message\":\"지원합니다\"}"))
        .andExpect(status().isConflict());
  }

  @Test
  void careFailuresKeepTheirStatusAndReportASpecificCode() throws Exception {
    Cookie owner = login("demo-member-1@townpet.local");
    Cookie caregiver = login("demo-member-2@townpet.local");
    java.time.Instant start = java.time.Instant.now().plusSeconds(3600);
    MvcResult created = mockMvc.perform(
            post("/api/v1/care/requests")
                .cookie(owner)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"title\":\"다음 주 돌봄\",\"description\":\"산책\",\"location\":\"마포구\",\"startsAt\":\""
                    + start
                    + "\",\"endsAt\":\""
                    + start.plusSeconds(3600)
                    + "\",\"rewardHint\":\"없음\"}"))
        .andExpect(status().isCreated())
        .andReturn();
    String requestId = new com.fasterxml.jackson.databind.ObjectMapper()
        .readTree(created.getResponse().getContentAsString()).path("id").asText();

    // Unknown request -> 404
    mockMvc.perform(
            post("/api/v1/care/requests/{requestId}/applications", java.util.UUID.randomUUID())
                .cookie(caregiver)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"message\":\"지원합니다\"}"))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("CARE_NOT_FOUND"));
    // The requester cannot apply to their own request -> 400
    mockMvc.perform(
            post("/api/v1/care/requests/{requestId}/applications", requestId)
                .cookie(owner)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"message\":\"내 요청에 지원\"}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("CARE_INVALID_REQUEST"));
    // Only the requester may list applications -> 403
    mockMvc.perform(
            get("/api/v1/care/requests/{requestId}/applications", requestId).cookie(caregiver))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("CARE_ACCESS_DENIED"));
    // A stale version cannot cancel -> 409
    mockMvc.perform(
            patch("/api/v1/care/requests/{requestId}/cancel", requestId)
                .cookie(owner)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"version\":99}"))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("CARE_VERSION_CONFLICT"));
  }

  @Test
  void ownerAcceptsSingleApplicantAndCompletesCareWithFeedback() throws Exception {
    Cookie owner = login("demo-member-1@townpet.local");
    Cookie caregiver = login("demo-member-2@townpet.local");

    MvcResult created =
        mockMvc
            .perform(
                post("/api/v1/care/requests")
                    .cookie(owner)
                    .with(csrf())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(
                        "{\"title\":\"산책 돌봄\",\"description\":\"저녁 산책\","
                            + "\"location\":\"마포구\",\"startsAt\":\"2030-01-01T10:00:00Z\","
                            + "\"endsAt\":\"2030-01-01T11:00:00Z\",\"rewardHint\":\"간식\"}"))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.status").value("OPEN"))
            .andReturn();
    String requestId =
        new com.fasterxml.jackson.databind.ObjectMapper()
            .readTree(created.getResponse().getContentAsString())
            .path("id")
            .asText();

    MvcResult applied =
        mockMvc
            .perform(
                post("/api/v1/care/requests/{requestId}/applications", requestId)
                    .cookie(caregiver)
                    .with(csrf())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"message\":\"도와드릴게요\"}"))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.status").value("PENDING"))
            .andReturn();
    String applicationId =
        new com.fasterxml.jackson.databind.ObjectMapper()
            .readTree(applied.getResponse().getContentAsString())
            .path("id")
            .asText();
    long applicationVersion =
        new com.fasterxml.jackson.databind.ObjectMapper()
            .readTree(applied.getResponse().getContentAsString())
            .path("version")
            .asLong();

    MvcResult assignment =
        mockMvc
            .perform(
                post(
                        "/api/v1/care/requests/{requestId}/applications/{applicationId}/accept",
                        requestId,
                        applicationId)
                    .cookie(owner)
                    .with(csrf())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"version\":" + applicationVersion + "}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("MATCHED"))
            .andReturn();
    String assignmentId =
        new com.fasterxml.jackson.databind.ObjectMapper()
            .readTree(assignment.getResponse().getContentAsString())
            .path("id")
            .asText();
    long assignmentVersion =
        new com.fasterxml.jackson.databind.ObjectMapper()
            .readTree(assignment.getResponse().getContentAsString())
            .path("version")
            .asLong();

    mockMvc
        .perform(get("/api/v1/care/requests/{id}", requestId))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("MATCHED"));

    var complete =
        send(
            patch("/api/v1/care/assignments/{id}/status", assignmentId),
            owner,
            "{\"status\":\"COMPLETED\",\"version\":" + assignmentVersion + "}");
    mockMvc
        .perform(complete)
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("CARE_STATE_CONFLICT"));
    jdbc.update(
        "UPDATE care_request SET starts_at = now() - interval '1 hour' WHERE id = ?::uuid",
        requestId);

    MvcResult completed =
        mockMvc
            .perform(complete)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("COMPLETED"))
            .andReturn();
    long completedVersion =
        new com.fasterxml.jackson.databind.ObjectMapper()
            .readTree(completed.getResponse().getContentAsString())
            .path("version")
            .asLong();
    org.assertj.core.api.Assertions.assertThat(completedVersion).isGreaterThan(assignmentVersion);
    expectRequestStatus(requestId, "MATCHED");
    assertThat(SentNotifications.titles(jdbc, "demo-member-2@townpet.local", "/care/" + requestId))
        .containsExactly("돌봄 지원이 수락되었습니다", "돌봄이 완료되었습니다");
    mockMvc
        .perform(get("/api/v1/members/me/activity").cookie(owner))
        .andExpect(jsonPath("$.items[?(@.targetPath == '/care/" + requestId + "')].status").value("COMPLETED"));
    mockMvc
        .perform(get("/api/v1/members/me/activity?joined=true").cookie(caregiver))
        .andExpect(jsonPath("$.items[?(@.targetPath == '/care/" + requestId + "')].status").value("COMPLETED"));

    mockMvc
        .perform(
            post("/api/v1/care/assignments/{id}/feedback", assignmentId)
                .cookie(owner)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"body\":\"안전하게 완료했습니다\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.body").value("안전하게 완료했습니다"));
    mockMvc
        .perform(get("/api/v1/care/assignments/{id}/feedback", assignmentId).cookie(caregiver))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].body").value("안전하게 완료했습니다"));
    mockMvc
        .perform(
            get("/api/v1/care/assignments/{id}/feedback", assignmentId)
                .cookie(login("demo-member-3@townpet.local")))
        .andExpect(status().isForbidden());
  }

  @Test
  void acceptingThroughTheDecisionEndpointIsRejectedAndTheRealAcceptStillWorks() throws Exception {
    Cookie owner = login("demo-member-1@townpet.local");
    String requestId = createRequest(owner);
    JsonNode application = applyTo(requestId, login("demo-member-2@townpet.local"));

    mockMvc
        .perform(
            patch(
                    "/api/v1/care/requests/{requestId}/applications/{applicationId}",
                    requestId,
                    application.path("id").asText())
                .cookie(owner)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "{\"status\":\"ACCEPTED\",\"version\":" + application.path("version") + "}"))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("CARE_STATE_CONFLICT"));

    accept(owner, requestId, application);
    expectRequestStatus(requestId, "MATCHED");
  }

  @ParameterizedTest
  @CsvSource({
    "CANCELLED_BY_REQUESTER, demo-member-1@townpet.local",
    "ABORTED, demo-member-2@townpet.local"
  })
  void endingAnAssignmentEarlyCancelsItsRequestAndTellsTheOther(String next, String actor) throws Exception {
    Cookie owner = login("demo-member-1@townpet.local");
    String requestId = createRequest(owner);
    JsonNode application = applyTo(requestId, login("demo-member-2@townpet.local"));
    JsonNode assignment = accept(owner, requestId, application);

    mockMvc
        .perform(
            patch("/api/v1/care/assignments/{id}/status", assignment.path("id").asText())
                .cookie(login(actor))
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "{\"status\":\"" + next + "\",\"version\":" + assignment.path("version") + "}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value(next));

    expectRequestStatus(requestId, "CANCELLED");
    if (actor.equals("demo-member-1@townpet.local")) {
      assertThat(SentNotifications.titles(jdbc, "demo-member-2@townpet.local", "/care/" + requestId))
        .containsExactly("돌봄 지원이 수락되었습니다", "확정된 돌봄이 취소되었습니다");
    } else {
      assertThat(SentNotifications.titles(jdbc, actor.replace("2", "1"), "/care/" + requestId))
        .containsExactly("돌봄 지원이 도착했습니다", "확정된 돌봄이 취소되었습니다");
    }
  }

  @Test
  void aCaregiverWhoCancelsInTimeOpensTheRequestForTheOthersAgain() throws Exception {
    Cookie owner = login("demo-member-3@townpet.local");
    Cookie caregiver = login("demo-member-2@townpet.local");
    Cookie other = login("demo-member-1@townpet.local");
    String id = createRequest(owner);
    JsonNode chosen = applyTo(id, caregiver);
    JsonNode waiting = applyTo(id, other);
    JsonNode first = accept(owner, id, chosen);

    cancelAsCaregiver(first, caregiver);

    expectRequestStatus(id, "OPEN");
    assertThat(SentNotifications.titles(jdbc, "demo-member-3@townpet.local", "/care/" + id))
        .last()
        .isEqualTo("돌보미가 취소해 다시 모집합니다");
    assertThat(SentNotifications.titles(jdbc, "demo-member-1@townpet.local", "/care/" + id))
        .containsExactly("돌봄 지원이 거절되었습니다", "지원한 돌봄 요청이 다시 모집합니다");
    String own = "/api/v1/care/requests/" + id + "/applications/me";
    mockMvc.perform(get(own).cookie(caregiver)).andExpect(jsonPath("$.status").value("WITHDRAWN"));
    JsonNode again = json(mockMvc.perform(get(own).cookie(other)));
    assertThat(again.path("status").asText()).isEqualTo("PENDING");
    assertThat(again.path("id")).isEqualTo(waiting.path("id"));

    JsonNode second = accept(owner, id, again);
    expectRequestStatus(id, "MATCHED");
    String assignment = "/api/v1/care/requests/" + id + "/assignment";
    mockMvc.perform(get(assignment).cookie(owner)).andExpect(jsonPath("$.id").value(second.path("id").asText()));
    mockMvc.perform(get(assignment).cookie(caregiver)).andExpect(status().isForbidden());
  }

  @Test
  void anAnsweredApplicationStaysDeclinedAndALateCancellationEndsTheRequest() throws Exception {
    Cookie owner = login("demo-member-3@townpet.local");
    Cookie caregiver = login("demo-member-2@townpet.local");
    Cookie refused = login("demo-member-1@townpet.local");
    String id = createRequest(owner);
    JsonNode answered = applyTo(id, refused);
    String applications = "/api/v1/care/requests/" + id + "/applications/";
    mockMvc
        .perform(
            send(
                patch(applications + answered.path("id").asText()),
                owner,
                "{\"status\":\"DECLINED\",\"version\":" + answered.path("version") + "}"))
        .andExpect(status().isOk());
    cancelAsCaregiver(accept(owner, id, applyTo(id, caregiver)), caregiver);
    mockMvc.perform(get(applications + "me").cookie(refused)).andExpect(jsonPath("$.status").value("DECLINED"));

    JsonNode late = accept(owner, id, applyTo(id, caregiver));
    jdbc.update("UPDATE care_request SET starts_at = now() - interval '1 minute' WHERE id = ?::uuid", id);
    cancelAsCaregiver(late, caregiver);
    expectRequestStatus(id, "CANCELLED");
  }

  private void cancelAsCaregiver(JsonNode assignment, Cookie caregiver) throws Exception {
    mockMvc
        .perform(
            send(
                patch("/api/v1/care/assignments/{id}/status", assignment.path("id").asText()),
                caregiver,
                "{\"status\":\"CANCELLED_BY_CAREGIVER\",\"version\":" + assignment.path("version") + "}"))
        .andExpect(status().isOk());
  }

  @Test
  void applicantsLearnThatTheyWereDeclinedOrThatTheRequestWasCancelled() throws Exception {
    Cookie owner = login("demo-member-1@townpet.local");
    Cookie second = login("demo-member-2@townpet.local");
    Cookie third = login("demo-member-3@townpet.local");

    String declined = createRequest(owner);
    JsonNode application = applyTo(declined, second);
    mockMvc
        .perform(get("/api/v1/care/requests/{id}/applications", declined).cookie(owner))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].applicantNickname").value("보리네집"));
    mockMvc
        .perform(
            patch(
                    "/api/v1/care/requests/{requestId}/applications/{applicationId}",
                    declined,
                    application.path("id").asText())
                .cookie(owner)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\":\"DECLINED\",\"version\":" + application.path("version") + "}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("DECLINED"));
    assertThat(SentNotifications.titles(jdbc, "demo-member-2@townpet.local", "/care/" + declined))
        .containsExactly("돌봄 지원이 거절되었습니다");

    String matched = createRequest(owner);
    JsonNode chosen = applyTo(matched, second);
    applyTo(matched, third);
    accept(owner, matched, chosen);
    assertThat(SentNotifications.titles(jdbc, "demo-member-2@townpet.local", "/care/" + matched))
        .containsExactly("돌봄 지원이 수락되었습니다");
    assertThat(SentNotifications.titles(jdbc, "demo-member-3@townpet.local", "/care/" + matched))
        .containsExactly("돌봄 지원이 거절되었습니다");

    String cancelled = createRequest(owner);
    applyTo(cancelled, second);
    mockMvc
        .perform(
            patch("/api/v1/care/requests/{id}/cancel", cancelled)
                .cookie(owner)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"version\":0}"))
        .andExpect(status().isOk());
    assertThat(SentNotifications.titles(jdbc, "demo-member-2@townpet.local", "/care/" + cancelled))
        .containsExactly("지원한 돌봄 요청이 취소되었습니다");
    mockMvc
        .perform(get("/api/v1/members/me/activity?joined=true").cookie(second))
        .andExpect(jsonPath("$.items[0].status").value("CANCELLED"));
  }

  @Test
  void aBlockOrAStartedRequestStopsTheAcceptanceButNotTheRefusal() throws Exception {
    Cookie owner = login("demo-member-2@townpet.local");
    String requestId = createRequest(owner);
    JsonNode application = applyTo(requestId, login("demo-member-3@townpet.local"));
    String address = "/api/v1/care/requests/" + requestId + "/applications/" + application.path("id").asText();
    String version = "\"version\":" + application.path("version");
    var accept = send(post(address + "/accept"), owner, "{" + version + "}");

    blockOwner();
    try {
      mockMvc.perform(accept).andExpect(status().isNotFound());
    } finally {
      unblock();
    }
    jdbc.update(
        "UPDATE care_request SET starts_at = now() - interval '1 minute' WHERE id = ?::uuid",
        requestId);
    mockMvc.perform(accept).andExpect(status().isConflict());
    expectRequestStatus(requestId, "OPEN");

    mockMvc
        .perform(send(patch(address), owner, "{\"status\":\"DECLINED\"," + version + "}"))
        .andExpect(status().isOk());
  }

  @Test
  void aBlockOrAStartedOpportunityStopsTheAcceptanceOfAVolunteerButNotTheRefusal()
      throws Exception {
    Cookie owner = login("demo-member-2@townpet.local");
    String id =
        json(mockMvc.perform(
                send(
                    post("/api/v1/volunteer"),
                    owner,
                    "{\"title\":\"봉사\",\"description\":\"도움\",\"organization\":\"센터\","
                        + "\"location\":\"마포\",\"startsAt\":\"2030-01-01T10:00:00Z\",\"capacity\":5}")))
            .path("id")
            .asText();
    String applications = "/api/v1/volunteer/" + id + "/applications";
    mockMvc
        .perform(
            send(post(applications), login("demo-member-3@townpet.local"), "{\"message\":\"할게요\"}"))
        .andExpect(status().isCreated());
    String application =
        json(mockMvc.perform(get(applications).cookie(owner))).path(0).path("id").asText();
    String address = applications + "/" + application;
    var accept = send(patch(address), owner, "{\"status\":\"ACCEPTED\"}");

    blockOwner();
    try {
      mockMvc.perform(accept).andExpect(status().isNotFound());
    } finally {
      unblock();
    }
    jdbc.update(
        "UPDATE volunteer_opportunity SET starts_at = now() - interval '1 minute' WHERE id = ?::uuid",
        id);
    mockMvc.perform(accept).andExpect(status().isConflict());
    mockMvc
        .perform(send(patch(address), owner, "{\"status\":\"DECLINED\"}"))
        .andExpect(status().isOk());
  }

  @Test
  void anApplicationArrivingDuringAnAcceptanceIsNotLeftWithoutAnAnswer() throws Exception {
    Cookie owner = login("demo-member-2@townpet.local");
    String id = createRequest(owner);
    JsonNode chosen = applyTo(id, login("demo-member-1@townpet.local"));
    UUID ownerId = memberId("demo-member-2@townpet.local");
    UUID late = memberId("demo-member-3@townpet.local");
    UUID requestId = UUID.fromString(id);

    CompletableFuture<?> application =
        Objects.requireNonNull(
            new TransactionTemplate(transactions)
                .execute(
                    status -> {
                      assignments.accept(
                          ownerId,
                          requestId,
                          UUID.fromString(chosen.path("id").asText()),
                          chosen.path("version").asLong());
                      CompletableFuture<?> other =
                          CompletableFuture.runAsync(
                              () -> applicationService.apply(late, requestId, "저도요"));
                      // It waits for this transaction; without the lock it ends here.
                      try {
                        other.get(1, TimeUnit.SECONDS);
                      } catch (Exception waiting) {
                        assertThat(waiting).isInstanceOf(TimeoutException.class);
                      }
                      return other;
                    }));

    assertThat(application).failsWithin(java.time.Duration.ofSeconds(10));
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM care_application WHERE request_id = ? AND status = 'PENDING'",
                Integer.class,
                requestId))
        .isZero();
  }

  private static org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder send(
      org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder request,
      Cookie member,
      String body) {
    return request
        .cookie(member)
        .with(csrf())
        .contentType(MediaType.APPLICATION_JSON)
        .content(body);
  }

  private UUID memberId(String email) {
    return Objects.requireNonNull(
        jdbc.queryForObject(
            "SELECT member_id FROM identity_credential WHERE email = ?", UUID.class, email));
  }

  private void blockOwner() {
    jdbc.update(
        "INSERT INTO relationship_block VALUES (gen_random_uuid(), ?, ?, now())",
        memberId("demo-member-3@townpet.local"),
        memberId("demo-member-2@townpet.local"));
  }

  private void unblock() {
    jdbc.update(
        "DELETE FROM relationship_block WHERE blocker_member_id = ?",
        memberId("demo-member-3@townpet.local"));
  }

  private String createRequest(Cookie owner) throws Exception {
    Instant start = Instant.now().plusSeconds(86400);
    return json(
            mockMvc
                .perform(
                    post("/api/v1/care/requests")
                        .cookie(owner)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                            "{\"title\":\"산책 돌봄\",\"description\":\"저녁 산책\","
                                + "\"location\":\"마포구\",\"startsAt\":\""
                                + start
                                + "\",\"endsAt\":\""
                                + start.plusSeconds(3600)
                                + "\"}"))
                .andExpect(status().isCreated()))
        .path("id")
        .asText();
  }

  private JsonNode applyTo(String requestId, Cookie caregiver) throws Exception {
    return json(
        mockMvc
            .perform(
                post("/api/v1/care/requests/{requestId}/applications", requestId)
                    .cookie(caregiver)
                    .with(csrf())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"message\":\"도와드릴게요\"}"))
            .andExpect(status().isCreated()));
  }

  private JsonNode accept(Cookie owner, String requestId, JsonNode application) throws Exception {
    return json(
        mockMvc
            .perform(
                post(
                        "/api/v1/care/requests/{requestId}/applications/{applicationId}/accept",
                        requestId,
                        application.path("id").asText())
                    .cookie(owner)
                    .with(csrf())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"version\":" + application.path("version") + "}"))
            .andExpect(status().isOk()));
  }

  private void expectRequestStatus(String requestId, String expected) throws Exception {
    mockMvc
        .perform(get("/api/v1/care/requests/{id}", requestId))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value(expected));
  }

  private static JsonNode json(ResultActions result) throws Exception {
    return new ObjectMapper().readTree(result.andReturn().getResponse().getContentAsString());
  }

  /** One sign-in for each account, because the server limits how often an address signs in. */
  private Cookie login(String email) throws Exception {
    Cookie earlier = SESSIONS.get(email);
    if (earlier != null) return earlier;
    MvcResult login =
        mockMvc
            .perform(
                post("/api/v1/auth/sessions")
                    .with(csrf())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"email\":\"" + email + "\",\"password\":\"townpet-demo-123!\"}"))
            .andExpect(status().isCreated())
            .andReturn();
    Cookie session = Objects.requireNonNull(login.getResponse().getCookie("SESSION"));
    SESSIONS.put(email, session);
    return session;
  }
}
