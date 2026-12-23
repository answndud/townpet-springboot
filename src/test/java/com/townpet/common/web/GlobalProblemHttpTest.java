package com.townpet.common.web;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@SpringBootTest(
    properties = {
      "spring.datasource.url=jdbc:h2:mem:problem-http;MODE=PostgreSQL;DB_CLOSE_DELAY=-1;INIT=CREATE DOMAIN IF NOT EXISTS CITEXT AS VARCHAR(320)",
      "spring.datasource.username=sa",
      "spring.datasource.password=",
      "spring.jpa.hibernate.ddl-auto=create-drop",
      "spring.flyway.enabled=false",
      "spring.sql.init.mode=always",
      "spring.sql.init.schema-locations=classpath:security-rate-limit-h2.sql",
      "spring.session.jdbc.initialize-schema=always",
      "spring.modulith.events.jdbc.schema-initialization.enabled=true"
    })
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Tag("integration")
class GlobalProblemHttpTest {
  @Autowired MockMvc mockMvc;

  @Test
  void methodValidationUsesProblemContract() throws Exception {
    mockMvc
        .perform(get("/api/v1/discovery").param("limit", "0"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
        .andExpect(jsonPath("$.traceId").isNotEmpty())
        .andExpect(header().exists(RequestTraceFilter.HEADER));
  }

  @Test
  void requestBodyValidationUsesProblemContract() throws Exception {
    mockMvc
        .perform(
            post("/api/v1/auth/sessions")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {"title":"", "body":""}
                    """))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
        .andExpect(jsonPath("$.traceId").isNotEmpty())
        .andExpect(jsonPath("$.fieldErrors").isArray())
        .andExpect(header().exists(RequestTraceFilter.HEADER));
  }

  @Test
  void missingPublicResourceUsesProblemContract() throws Exception {
    mockMvc
        .perform(get("/api/v1/catalog/neighborhoods/does-not-exist"))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"))
        .andExpect(header().exists(RequestTraceFilter.HEADER));
  }

  @Test
  void securityFilterAuthenticationFailureUsesProblemContract() throws Exception {
    mockMvc
        .perform(get("/api/v1/members/me"))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"))
        .andExpect(jsonPath("$.traceId").isNotEmpty())
        .andExpect(header().exists(RequestTraceFilter.HEADER));
  }

  @Test
  void securityFilterAuthorizationFailureUsesProblemContract() throws Exception {
    mockMvc
        .perform(get("/api/admin/policies").with(user("member").roles("MEMBER")))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("FORBIDDEN"))
        .andExpect(jsonPath("$.traceId").isNotEmpty())
        .andExpect(header().exists(RequestTraceFilter.HEADER));
  }

  @Test
  void unsupportedMethodIsNotAServerError() throws Exception {
    mockMvc
        .perform(get("/api/v1/auth/sessions"))
        .andExpect(status().isMethodNotAllowed())
        .andExpect(header().string(HttpHeaders.ALLOW, containsString("POST")))
        .andExpect(jsonPath("$.code").value("METHOD_NOT_ALLOWED"));
  }

  @Test
  void malformedClientInputIsNotAServerError() throws Exception {
    String badDateCursor =
        Base64.getUrlEncoder()
            .withoutPadding()
            .encodeToString(
                "not-a-date|0198f342-13d7-7000-8000-000000000005"
                    .getBytes(StandardCharsets.UTF_8));
    List<MockHttpServletRequestBuilder> requests =
        List.of(
            post("/api/guest/posts")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {"password":"guest-password", "title":"제목", "body":"본문"}
                    """),
            get("/api/v1/discovery").param("cursor", badDateCursor),
            get("/api/posts").param("cursor", badDateCursor),
            get("/api/v1/discovery/popular").param("limit", "0"),
            post("/api/guest/authors")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"password\":\"" + "가".repeat(30) + "\"}"));
    for (MockHttpServletRequestBuilder request : requests) {
      mockMvc.perform(request).andExpect(status().isBadRequest());
    }
  }
}
