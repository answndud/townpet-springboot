package com.townpet.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.townpet.support.PostgresSpringTest;
import com.townpet.support.SentNotifications;
import jakarta.servlet.http.Cookie;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@PostgresSpringTest
class AccountDeletionTest {
  private static final String PASSWORD = "Harbor-lamp-27";
  private static final String PATH = "/api/v1/auth/account-deletion";

  @Autowired MockMvc mockMvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired PasswordEncoder passwords;

  @Test
  void leavingRemovesPersonalDataAndKeepsThePostsWithoutAName() throws Exception {
    UUID leaver = member("leaver", false);
    UUID other = member("other", false);
    Cookie session = login("leaver");
    Cookie secondDevice = login("leaver");
    UUID post = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO publication (id, author_member_id, title, body, type, lifecycle, created_at,"
            + " updated_at) VALUES (?, ?, '남는 글', '본문', 'FREE_BOARD', 'ACTIVE', now(), now())",
        post,
        leaver);
    jdbc.update("INSERT INTO member_profile (member_id, bio) VALUES (?, '소개')", leaver);
    jdbc.update(
        "INSERT INTO member_pet (id, member_id, name, species) VALUES (?, ?, '초코', '강아지')",
        UUID.randomUUID(),
        leaver);
    jdbc.update(
        "INSERT INTO notification (id, event_id, recipient_member_id, type, title, body)"
            + " VALUES (?, ?, ?, 'SYSTEM', '알림', '내용')",
        UUID.randomUUID(),
        UUID.randomUUID(),
        leaver);
    jdbc.update(
        "INSERT INTO member_policy_consent (member_id, policy_key, version, agreed_at)"
            + " VALUES (?, 'TERMS', 1, now())",
        leaver);
    follow(leaver, other);
    follow(other, leaver);
    block(leaver, member("blocked", false));
    block(member("blocker", false), leaver);
    UUID careRequest = careRequest(other);
    jdbc.update(
        "INSERT INTO care_application (id, request_id, applicant_member_id, message)"
            + " VALUES (?, ?, ?, '지원합니다')",
        UUID.randomUUID(),
        careRequest,
        leaver);
    UUID volunteering = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO volunteer_opportunity (id, publisher_member_id, title, description,"
            + " organization, location, starts_at, capacity, status)"
            + " VALUES (?, ?, '봉사', '설명', '단체', '장소', now() + interval '3 days', 1, 'FULL')",
        volunteering,
        other);
    jdbc.update(
        "INSERT INTO volunteer_application (id, opportunity_id, applicant_member_id, message, status)"
            + " VALUES (?, ?, ?, '신청합니다', 'ACCEPTED')",
        UUID.randomUUID(),
        volunteering,
        leaver);

    delete(session, "Wrong-password-1")
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("PASSWORD_MISMATCH"));
    delete(session, PASSWORD).andExpect(status().isNoContent());

    mockMvc.perform(get("/api/v1/members/me").cookie(session)).andExpect(status().isUnauthorized());
    mockMvc
        .perform(get("/api/v1/members/me").cookie(secondDevice))
        .andExpect(status().isUnauthorized());
    send("/api/v1/auth/sessions", credentials("leaver")).andExpect(status().isUnauthorized());
    mockMvc
        .perform(get("/api/v1/publications/" + post))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.title").value("남는 글"))
        .andExpect(jsonPath("$.authorNickname").value("탈퇴한 회원"));
    mockMvc
        .perform(get("/api/v1/members/" + leaver).cookie(login("other")))
        .andExpect(status().isNotFound());

    assertThat(count("member_account WHERE email = 'leaver@example.com'")).isZero();
    assertThat(count("identity_credential WHERE member_id = '" + leaver + "'")).isZero();
    assertThat(count("member_profile WHERE member_id = '" + leaver + "'")).isZero();
    assertThat(count("member_policy_consent WHERE member_id = '" + leaver + "'")).isZero();
    assertThat(count("member_pet WHERE member_id = '" + leaver + "'")).isZero();
    assertThat(count("notification WHERE recipient_member_id = '" + leaver + "'")).isZero();
    assertThat(
            count(
                "relationship_follow WHERE '%s' IN (follower_member_id, followed_member_id)"
                    .formatted(leaver)))
        .isZero();
    assertThat(count("relationship_block WHERE blocker_member_id = '" + leaver + "'")).isZero();
    assertThat(count("relationship_block WHERE blocked_member_id = '" + leaver + "'")).isOne();
    assertThat(
            count(
                "care_application WHERE applicant_member_id = '%s' AND status = 'WITHDRAWN'"
                    .formatted(leaver)))
        .isOne();
    assertThat(count("volunteer_application WHERE applicant_member_id = '" + leaver + "'"))
        .isZero();
    assertThat(count("volunteer_opportunity WHERE id = '" + volunteering + "' AND status = 'OPEN'"))
        .isOne();

    send(
            "/api/v1/auth/registrations",
            "{\"email\":\"leaver@example.com\",\"password\":\"%s\",\"nickname\":\"leaver\",\"agreed\":true,\"termsVersion\":1,\"privacyVersion\":1}"
                .formatted(PASSWORD))
        .andExpect(status().isAccepted());
    assertThat(count("member_account WHERE email = 'leaver@example.com'")).isOne();
  }

  // Proven: caught a query on a table that no longer exists (c6795e2).
  @Test
  void unfinishedActivitiesHaveToBeEndedFirst() throws Exception {
    UUID host = member("host", false);
    UUID owner = member("petowner", false);
    UUID listing = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO market_listing (id, owner_member_id, kind, title, description)"
            + " VALUES (?, ?, 'SHARE', '나눔', '설명')",
        listing,
        host);
    UUID gathering = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO gathering (id, host_member_id, title, description, location, starts_at,"
            + " capacity) VALUES (?, ?, '산책', '설명', '장소', now() + interval '2 days', 5)",
        gathering,
        owner);
    jdbc.update(
        "INSERT INTO gathering_participant (id, gathering_id, member_id) VALUES (?, ?, ?)",
        UUID.randomUUID(),
        gathering,
        host);
    UUID alert = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO lost_found_alert (id, reporter_member_id, kind, title, description,"
            + " last_seen_at, approx_location) VALUES (?, ?, 'LOST', '찾아요', '설명', now(),"
            + " ST_SetSRID(ST_MakePoint(127, 37.5), 4326)::geography)",
        alert,
        host);
    UUID careRequest = careRequest(owner);
    jdbc.update("UPDATE care_request SET status = 'MATCHED' WHERE id = ?", careRequest);
    jdbc.update(
        "INSERT INTO care_assignment (id, request_id, caregiver_member_id) VALUES (?, ?, ?)",
        UUID.randomUUID(),
        careRequest,
        host);
    Cookie session = login("host");

    mockMvc
        .perform(get(PATH).cookie(session))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.openActivities.length()").value(4));
    delete(session, PASSWORD)
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("OPEN_ACTIVITIES"));
    assertThat(count("identity_credential WHERE member_id = '" + host + "'")).isOne();

    jdbc.update("UPDATE market_listing SET status = 'CANCELLED' WHERE id = ?", listing);
    jdbc.update("DELETE FROM gathering_participant WHERE member_id = ?", host);
    jdbc.update(
        "UPDATE lost_found_alert SET status = 'CLOSED', close_reason = '종료' WHERE id = ?", alert);
    jdbc.update(
        "UPDATE care_assignment SET status = 'CANCELLED_BY_CAREGIVER' WHERE request_id = ?",
        careRequest);
    delete(session, PASSWORD).andExpect(status().isNoContent());
  }

  @Test
  void leavingTellsTheApplicantsOfAVolunteerPost() throws Exception {
    UUID publisher = member("shelter", false);
    UUID opportunity = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO volunteer_opportunity (id, publisher_member_id, title, description,"
            + " organization, location, starts_at, capacity)"
            + " VALUES (?, ?, '봉사', '설명', '단체', '장소', now() + interval '3 days', 5)",
        opportunity,
        publisher);
    jdbc.update(
        "INSERT INTO volunteer_application (id, opportunity_id, applicant_member_id, message)"
            + " VALUES (?, ?, ?, '신청합니다')",
        UUID.randomUUID(),
        opportunity,
        member("applicant", false));

    delete(login("shelter"), PASSWORD).andExpect(status().isNoContent());

    assertThat(SentNotifications.titles(jdbc, "applicant@example.com", "/volunteer/" + opportunity))
        .containsExactly("봉사 모집이 취소되었습니다");
  }

  @Test
  void anExampleAccountCannotBeDeleted() throws Exception {
    UUID example = member("example", true);

    delete(login("example"), PASSWORD)
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("ACCOUNT_PROTECTED"));

    assertThat(count("identity_credential WHERE member_id = '" + example + "'")).isOne();
  }

  private UUID member(String name, boolean locked) {
    UUID id = UUID.randomUUID();
    String email = name + "@example.com";
    jdbc.update(
        "INSERT INTO member_account (id, email, nickname) VALUES (?, ?, ?)", id, email, name);
    jdbc.update(
        "INSERT INTO identity_credential (id, member_id, email, password_hash, enabled, role,"
            + " lifecycle_locked, email_verified_at) VALUES (?, ?, ?, ?, true, 'MEMBER', ?, now())",
        UUID.randomUUID(),
        id,
        email,
        passwords.encode(PASSWORD),
        locked);
    return id;
  }

  private UUID careRequest(UUID requester) {
    UUID id = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO care_request (id, requester_member_id, title, description, location,"
            + " starts_at, ends_at) VALUES (?, ?, '돌봄', '설명', '장소', now() + interval '2 days',"
            + " now() + interval '3 days')",
        id,
        requester);
    return id;
  }

  private void follow(UUID from, UUID to) {
    jdbc.update(
        "INSERT INTO relationship_follow (id, follower_member_id, followed_member_id, created_at)"
            + " VALUES (?, ?, ?, now())",
        UUID.randomUUID(),
        from,
        to);
  }

  private void block(UUID from, UUID to) {
    jdbc.update(
        "INSERT INTO relationship_block (id, blocker_member_id, blocked_member_id, created_at)"
            + " VALUES (?, ?, ?, now())",
        UUID.randomUUID(),
        from,
        to);
  }

  private int count(String fromWhere) {
    Integer rows = jdbc.queryForObject("SELECT count(*) FROM " + fromWhere, Integer.class);
    return rows == null ? 0 : rows;
  }

  private static String credentials(String name) {
    return "{\"email\":\"%s@example.com\",\"password\":\"%s\"}".formatted(name, PASSWORD);
  }

  private Cookie login(String name) throws Exception {
    Cookie session =
        send("/api/v1/auth/sessions", credentials(name))
            .andExpect(status().isCreated())
            .andReturn()
            .getResponse()
            .getCookie("SESSION");
    assertThat(session).isNotNull();
    return session;
  }

  private ResultActions delete(Cookie session, String password) throws Exception {
    return mockMvc.perform(
        post(PATH)
            .cookie(session)
            .with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"password\":\"%s\"}".formatted(password)));
  }

  private ResultActions send(String path, String body) throws Exception {
    return mockMvc.perform(
        post(path).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body));
  }
}
