package com.townpet.identity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.townpet.support.PostgresSpringTest;
import jakarta.servlet.http.Cookie;
import java.util.Objects;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Characterizes who may reach which kind of endpoint: anonymous visitors, members and moderators
 * (with completed MFA). "Allowed" means the request got past authorization; the handler may still
 * answer 400 or 404. Anything not listed in {@code SecurityConfig} must stay behind
 * authentication.
 */
@PostgresSpringTest
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class SecurityAuthorizationMatrixTest {
  private static final String MISSING_ID = "00000000-0000-4000-8000-000000009999";

  /** Allowed past authorization (any status except 401/403). */
  private static final String ALLOWED = "ALLOWED";
  /** Rejected because nobody is signed in. */
  private static final String UNAUTHENTICATED = "UNAUTHENTICATED";
  /** Rejected because the signed-in account may not use the endpoint. */
  private static final String FORBIDDEN = "FORBIDDEN";

  @Autowired MockMvc mockMvc;

  private Cookie member;
  private Cookie moderator;

  @BeforeAll
  void signIn() throws Exception {
    member = login("demo-member-1@townpet.local");
    moderator = MfaTestSupport.completeEnrollment(mockMvc, login("demo-moderator@townpet.local"));
  }

  static Stream<Arguments> endpoints() {
    return Stream.of(
        // Public reads and health.
        row("GET", "/actuator/health", ALLOWED, ALLOWED, ALLOWED),
        row("GET", "/api/v1/auth/csrf", ALLOWED, ALLOWED, ALLOWED),
        row("GET", "/api/v1/discovery", ALLOWED, ALLOWED, ALLOWED),
        row("GET", "/api/v1/discovery/neighborhoods/" + MISSING_ID, ALLOWED, ALLOWED, ALLOWED),
        row("GET", "/api/v1/publications/" + MISSING_ID, ALLOWED, ALLOWED, ALLOWED),
        row("GET", "/api/v1/publications/" + MISSING_ID + "/comments", ALLOWED, ALLOWED, ALLOWED),
        row("GET", "/api/v1/contents/ADOPTION/" + MISSING_ID + "/comments", ALLOWED, ALLOWED, ALLOWED),
        row(
            "GET", "/api/v1/contents/ADOPTION/" + MISSING_ID + "/attachments", ALLOWED, ALLOWED, ALLOWED),
        row(
            "GET", "/api/v1/publications/" + MISSING_ID + "/attachments", ALLOWED, ALLOWED, ALLOWED),
        row(
            "GET", "/api/v1/publications/" + MISSING_ID + "/attachments/" + MISSING_ID, ALLOWED, ALLOWED, ALLOWED),
        row(
            "GET", "/api/v1/publications/" + MISSING_ID + "/share-image", ALLOWED, ALLOWED, ALLOWED),
        row("GET", "/api/v1/lost-found/alerts", ALLOWED, ALLOWED, ALLOWED),
        row("GET", "/sitemap-posts.xml", ALLOWED, ALLOWED, ALLOWED),
        row("GET", "/api/v1/posting-rules", ALLOWED, ALLOWED, ALLOWED),
        row("GET", "/api/v1/example-members", ALLOWED, ALLOWED, ALLOWED),
        row("GET", "/api/v1/policies/TERMS", ALLOWED, ALLOWED, ALLOWED),
        row("GET", "/api/v1/notices", ALLOWED, ALLOWED, ALLOWED),
        // Public writes: sign-in, telemetry and guest flows.
        row("POST", "/api/v1/auth/sessions", ALLOWED, ALLOWED, ALLOWED),
        row("POST", "/api/v1/auth/registrations", ALLOWED, ALLOWED, ALLOWED),
        row("POST", "/api/search/log", ALLOWED, ALLOWED, ALLOWED),
        row("POST", "/api/guest/authors", ALLOWED, ALLOWED, ALLOWED),
        // Member-only operations: staff review accounts are turned away.
        // The body is valid so validation does not answer 400 before method security runs.
        row(
            "POST",
            "/api/v1/publications",
            "{\"title\":\"제목\",\"body\":\"본문\"}",
            UNAUTHENTICATED,
            ALLOWED,
            FORBIDDEN),
        row(
            "PUT",
            "/api/v1/publications/" + MISSING_ID + "/comments/" + MISSING_ID + "/like",
            "{\"active\":true}",
            UNAUTHENTICATED,
            ALLOWED,
            FORBIDDEN),
        row(
            "PUT",
            "/api/v1/publications/" + MISSING_ID + "/bookmark",
            "{\"active\":true}",
            UNAUTHENTICATED,
            ALLOWED,
            FORBIDDEN),
        row(
            "PUT",
            "/api/v1/lost-found/sightings/" + MISSING_ID,
            "{\"seenAt\":\"2026-08-11T10:00:00Z\",\"description\":\"x\",\"version\":0}",
            UNAUTHENTICATED,
            ALLOWED,
            FORBIDDEN),
        row("DELETE", "/api/v1/contents/ADOPTION/" + MISSING_ID, UNAUTHENTICATED, ALLOWED, FORBIDDEN),
        row(
            "DELETE",
            "/api/v1/lost-found/sightings/" + MISSING_ID,
            UNAUTHENTICATED,
            ALLOWED,
            FORBIDDEN),
        row(
            "GET",
            "/api/v1/volunteer/" + MISSING_ID + "/applications/me",
            UNAUTHENTICATED,
            ALLOWED,
            FORBIDDEN),
        row(
            "DELETE",
            "/api/v1/volunteer/" + MISSING_ID + "/applications/me",
            UNAUTHENTICATED,
            ALLOWED,
            FORBIDDEN),
        row(
            "GET",
            "/api/v1/care/requests/" + MISSING_ID + "/applications/me",
            UNAUTHENTICATED,
            ALLOWED,
            FORBIDDEN),
        row(
            "DELETE",
            "/api/v1/care/requests/" + MISSING_ID + "/applications/me",
            UNAUTHENTICATED,
            ALLOWED,
            FORBIDDEN),
        row(
            "GET",
            "/api/v1/care/assignments/" + MISSING_ID + "/feedback",
            UNAUTHENTICATED,
            ALLOWED,
            FORBIDDEN),
        row(
            "DELETE",
            "/api/v1/gatherings/" + MISSING_ID + "/participants/" + MISSING_ID,
            UNAUTHENTICATED,
            ALLOWED,
            FORBIDDEN),
        row(
            "GET",
            "/api/v1/contact-memos/CARE/" + MISSING_ID,
            UNAUTHENTICATED,
            ALLOWED,
            FORBIDDEN),
        row(
            "PUT",
            "/api/v1/contact-memos/CARE/" + MISSING_ID,
            "{\"body\":\"m\",\"version\":0}",
            UNAUTHENTICATED,
            ALLOWED,
            FORBIDDEN),
        row(
            "GET",
            "/api/v1/marketplace/listings/" + MISSING_ID + "/possible-buyers",
            UNAUTHENTICATED,
            ALLOWED,
            FORBIDDEN),
        row(
            "DELETE",
            "/api/v1/marketplace/listings/" + MISSING_ID + "/reservation",
            UNAUTHENTICATED,
            ALLOWED,
            FORBIDDEN),
        row(
            "GET",
            "/api/v1/contact-partners/ADOPTION/" + MISSING_ID,
            UNAUTHENTICATED,
            ALLOWED,
            FORBIDDEN),
        row(
            "PUT",
            "/api/v1/contact-partners/ADOPTION/" + MISSING_ID,
            "{\"memberId\":\"" + MISSING_ID + "\"}",
            UNAUTHENTICATED,
            ALLOWED,
            FORBIDDEN),
        row(
            "DELETE",
            "/api/v1/contact-partners/ADOPTION/" + MISSING_ID,
            UNAUTHENTICATED,
            ALLOWED,
            FORBIDDEN),
        row("GET", "/api/v1/notifications", UNAUTHENTICATED, ALLOWED, ALLOWED),
        row("GET", "/api/corrections/mine", UNAUTHENTICATED, ALLOWED, FORBIDDEN),
        row("PATCH", "/api/v1/notifications/read-all", UNAUTHENTICATED, ALLOWED, ALLOWED),
        row(
            "GET",
            "/api/v1/members/me/bookmarks/publications",
            UNAUTHENTICATED,
            ALLOWED,
            FORBIDDEN),
        row("GET", "/api/v1/discovery/following", UNAUTHENTICATED, ALLOWED, FORBIDDEN),
        row(
            "PUT",
            "/api/v1/members/me/nickname",
            "{\"nickname\":\"x\"}",
            UNAUTHENTICATED,
            ALLOWED,
            FORBIDDEN),
        row("GET", "/api/v1/members/me/relationships", UNAUTHENTICATED, ALLOWED, FORBIDDEN),
        row("GET", "/api/users/" + MISSING_ID + "/profile-summary", UNAUTHENTICATED, ALLOWED, ALLOWED),
        row("GET", "/api/v1/members/" + MISSING_ID + "/activity", UNAUTHENTICATED, ALLOWED, ALLOWED),
        row("GET", "/api/v1/members/me/activity", UNAUTHENTICATED, ALLOWED, FORBIDDEN),
        row("GET", "/api/v1/auth/account-deletion", UNAUTHENTICATED, ALLOWED, FORBIDDEN),
        row(
            "POST",
            "/api/v1/auth/account-deletion",
            "{\"password\":\"not-the-password\"}",
            UNAUTHENTICATED,
            ALLOWED,
            FORBIDDEN),
        // Guests and members report posts; staff act on them instead.
        row(
            "POST",
            "/api/v1/trust-reports",
            "{\"targetType\":\"GATHERING\",\"targetId\":\"" + MISSING_ID + "\",\"reason\":\"SPAM\"}",
            ALLOWED,
            ALLOWED,
            FORBIDDEN),
        row(
            "POST",
            "/api/corrections",
            "{\"kind\":\"INQUIRY\",\"title\":\"문의\",\"body\":\"내용\"}",
            ALLOWED,
            ALLOWED,
            FORBIDDEN),
        // Any signed-in account, staff included.
        row("GET", "/api/v1/members/me", UNAUTHENTICATED, ALLOWED, ALLOWED),
        // Moderator-only areas.
        row(
            "GET",
            "/api/v1/members/me/notification-emails",
            "",
            UNAUTHENTICATED,
            ALLOWED,
            FORBIDDEN),
        row(
            "PUT",
            "/api/v1/members/me/notification-emails",
            "{\"sightings\":true,\"comments\":false,\"applications\":false}",
            UNAUTHENTICATED,
            ALLOWED,
            FORBIDDEN),
        row(
            "POST",
            "/api/v1/notification-emails/unsubscribe?token=unknown",
            "",
            ALLOWED,
            ALLOWED,
            ALLOWED),
        row(
            "PUT",
            "/api/v1/auth/password",
            "{\"currentPassword\":\"wrong\",\"newPassword\":\"Quiet-river-58\"}",
            UNAUTHENTICATED,
            ALLOWED,
            FORBIDDEN),
        row(
            "PUT",
            "/api/admin/password",
            "{\"currentPassword\":\"wrong\",\"newPassword\":\"Quiet-river-58\",\"code\":\"000000\"}",
            UNAUTHENTICATED,
            FORBIDDEN,
            ALLOWED),
        row("GET", "/api/admin/recent", UNAUTHENTICATED, FORBIDDEN, ALLOWED),
        row("GET", "/api/admin/moderation-logs", UNAUTHENTICATED, FORBIDDEN, ALLOWED),
        row("GET", "/api/admin/comments", UNAUTHENTICATED, FORBIDDEN, ALLOWED),
        row("GET", "/api/admin/auth-audits", UNAUTHENTICATED, FORBIDDEN, ALLOWED),
        row("GET", "/api/admin/moderation/posts", UNAUTHENTICATED, FORBIDDEN, ALLOWED),
        row("GET", "/api/admin/dashboard", UNAUTHENTICATED, FORBIDDEN, ALLOWED),
        row("GET", "/api/admin/client-errors", UNAUTHENTICATED, FORBIDDEN, ALLOWED),
        row(
            "POST", "/api/v1/client-errors", "{\"name\":\"TypeError\",\"route\":\"/\"}",
            ALLOWED, ALLOWED, ALLOWED),
        row(
            "POST", "/api/admin/members/search", "{\"query\":\"x\"}",
            UNAUTHENTICATED, FORBIDDEN, ALLOWED),
        row("GET", "/api/admin/members/" + MISSING_ID, UNAUTHENTICATED, FORBIDDEN, ALLOWED),
        row(
            "POST", "/api/admin/moderation/users/warn", "{}",
            UNAUTHENTICATED, FORBIDDEN, ALLOWED),
        row(
            "PUT",
            "/api/admin/neighborhoods/" + MISSING_ID,
            "{\"name\":\"이름\"}",
            UNAUTHENTICATED,
            FORBIDDEN,
            ALLOWED),
        row(
            "PUT",
            "/api/admin/guides/" + MISSING_ID,
            "{\"kind\":\"CARE\",\"title\":\"제목\",\"summary\":\"요약\",\"content\":\"내용\",\"sourceName\":\"출처\"}",
            UNAUTHENTICATED,
            FORBIDDEN,
            ALLOWED),
        row(
            "PUT",
            "/api/admin/breeds/missing",
            "{\"species\":\"DOG\",\"name\":\"이름\",\"description\":\"설명\"}",
            UNAUTHENTICATED,
            FORBIDDEN,
            ALLOWED),
        row("GET", "/api/admin/policies", UNAUTHENTICATED, FORBIDDEN, ALLOWED),
        row("POST", "/api/admin/policies/TERMS/publish", UNAUTHENTICATED, FORBIDDEN, ALLOWED),
        row("GET", "/api/admin/notices", UNAUTHENTICATED, FORBIDDEN, ALLOWED),
        row("GET", "/api/admin/posting-rules", UNAUTHENTICATED, FORBIDDEN, ALLOWED),
        row("GET", "/api/admin/guest-blocks", UNAUTHENTICATED, FORBIDDEN, ALLOWED),
        row(
            "POST",
            "/api/admin/guest-blocks",
            "{\"kind\":\"COMMENT\",\"contentId\":\"" + MISSING_ID + "\"}",
            UNAUTHENTICATED,
            FORBIDDEN,
            ALLOWED),
        row(
            "DELETE",
            "/api/admin/guest-blocks/" + MISSING_ID,
            UNAUTHENTICATED,
            FORBIDDEN,
            ALLOWED),
        row(
            "PUT",
            "/api/admin/posting-rules/switches/SIGN_UP",
            "{\"on\":true}",
            UNAUTHENTICATED,
            FORBIDDEN,
            ALLOWED),
        row("GET", "/api/admin/popular-thresholds", UNAUTHENTICATED, FORBIDDEN, ALLOWED),
        row(
            "PATCH",
            "/api/admin/popular-thresholds",
            "{\"minLikes\":{\"DOG\":20}}",
            UNAUTHENTICATED,
            FORBIDDEN,
            ALLOWED),
        row("GET", "/api/admin/moderation/content", UNAUTHENTICATED, FORBIDDEN, ALLOWED),
        row(
            "PATCH",
            "/api/admin/moderation/content/GATHERING/" + MISSING_ID + "/visibility",
            UNAUTHENTICATED,
            FORBIDDEN,
            ALLOWED),
        row(
            "POST",
            "/api/admin/moderation/removals",
            "{\"kind\":\"PUBLICATION\",\"id\":\"" + MISSING_ID + "\",\"reason\":\"x\"}",
            UNAUTHENTICATED,
            FORBIDDEN,
            ALLOWED),
        row("PATCH", "/api/reports/bulk", UNAUTHENTICATED, FORBIDDEN, ALLOWED),
        row("GET", "/api/v1/operations/web-vitals/summary", UNAUTHENTICATED, FORBIDDEN, ALLOWED),
        row("GET", "/api/v1/trust-reports", UNAUTHENTICATED, FORBIDDEN, ALLOWED),
        row("GET", "/actuator/metrics", UNAUTHENTICATED, FORBIDDEN, ALLOWED),
        row("POST", "/api/v1/auth/mfa/enrollment", UNAUTHENTICATED, FORBIDDEN, ALLOWED),
        // Deny by default: anything that is not listed requires a signed-in account.
        row("GET", "/api/v1/not-a-real-route", UNAUTHENTICATED, ALLOWED, ALLOWED),
        row("POST", "/api/v1/not-a-real-route", UNAUTHENTICATED, ALLOWED, ALLOWED),
        row("GET", "/api/_test/anything", UNAUTHENTICATED, ALLOWED, ALLOWED));
  }

  private static Arguments row(
      String method, String path, String anonymous, String member, String moderator) {
    return row(method, path, "{}", anonymous, member, moderator);
  }

  private static Arguments row(
      String method, String path, String body, String anonymous, String member, String moderator) {
    return Arguments.of(method, path, body, anonymous, member, moderator);
  }

  @ParameterizedTest(name = "{0} {1}")
  @MethodSource("endpoints")
  void enforcesTheAuthorizationMatrix(
      String method,
      String path,
      String body,
      String anonymous,
      String member,
      String moderator)
      throws Exception {
    assertOutcome("anonymous", anonymous, send(method, path, body, null));
    assertOutcome("member", member, send(method, path, body, this.member));
    assertOutcome("moderator", moderator, send(method, path, body, this.moderator));
  }

  @Test
  void rejectsStateChangingRequestsWithoutACsrfToken() throws Exception {
    mockMvc
        .perform(
            post("/api/v1/publications")
                .cookie(member)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}"))
        .andExpect(status().isForbidden());
  }

  private int send(String method, String path, String body, Cookie session) throws Exception {
    MockHttpServletRequestBuilder builder = request(HttpMethod.valueOf(method), path);
    if (!"GET".equals(method)) {
      builder.with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body);
    }
    if (session != null) builder.cookie(session);
    return mockMvc.perform(builder).andReturn().getResponse().getStatus();
  }

  private static void assertOutcome(String actor, String expected, int status) {
    String label = actor + " expected " + expected + " but got HTTP " + status;
    switch (expected) {
      case ALLOWED -> {
        assertNotEquals(401, status, label);
        assertNotEquals(403, status, label);
      }
      case UNAUTHENTICATED -> assertEquals(401, status, label);
      case FORBIDDEN -> assertEquals(403, status, label);
      default -> throw new IllegalArgumentException(expected);
    }
  }

  private Cookie login(String email) throws Exception {
    var response =
        mockMvc
            .perform(
                post("/api/v1/auth/sessions")
                    .with(csrf())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"email\":\"" + email + "\",\"password\":\"townpet-demo-123!\"}"))
            .andReturn()
            .getResponse();
    assertEquals(201, response.getStatus(), email + " sign-in: " + response.getContentAsString());
    return Objects.requireNonNull(response.getCookie("SESSION"));
  }
}
