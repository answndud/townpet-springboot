package com.townpet.common.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import java.io.IOException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.slf4j.LoggerFactory;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class RequestTraceFilterTest {
  private final RequestTraceFilter filter = new RequestTraceFilter("test-build");
  private final Logger logger = (Logger) LoggerFactory.getLogger(RequestTraceFilter.class);
  private final ListAppender<ILoggingEvent> logs = new ListAppender<>();

  @BeforeEach
  void captureLogs() {
    logs.start();
    logger.addAppender(logs);
  }

  @AfterEach
  void releaseLogs() {
    logger.detachAppender(logs);
  }

  @Test
  void preservesSafeTraceIdAndClearsMdcAfterRequest() throws ServletException, IOException {
    MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/health");
    request.addHeader(RequestTraceFilter.HEADER, "portfolio:health-1");
    MockHttpServletResponse response = new MockHttpServletResponse();
    FilterChain chain = mock(FilterChain.class);

    filter.doFilter(request, response, chain);

    assertThat(response.getHeader(RequestTraceFilter.HEADER)).isEqualTo("portfolio:health-1");
    assertThat(org.slf4j.MDC.get("traceId")).isNull();
    verify(chain).doFilter(request, response);
  }

  @Test
  void doesNotPutQueryStringIntoMdcOrLogContext() throws ServletException, IOException {
    MockHttpServletRequest request = new MockHttpServletRequest("GET", "/password/reset");
    request.setQueryString("token=secret-reset-token&signature=secret-signature");
    MockHttpServletResponse response = new MockHttpServletResponse();

    filter.doFilter(
        request,
        response,
        (ignoredRequest, ignoredResponse) -> assertThat(org.slf4j.MDC.get("query")).isNull());

    assertThat(org.slf4j.MDC.get("query")).isNull();
  }

  @Test
  void replacesUnsafeTraceIdWithUuid() throws ServletException, IOException {
    MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/health");
    request.addHeader(RequestTraceFilter.HEADER, "invalid trace");
    MockHttpServletResponse response = new MockHttpServletResponse();

    filter.doFilter(request, response, mock(FilterChain.class));

    assertThat(response.getHeader(RequestTraceFilter.HEADER)).matches("[0-9a-f-]{36}");
  }

  @ParameterizedTest
  @ValueSource(
      strings = {"/actuator/health", "/actuator/health/readiness", "/actuator/health/liveness"})
  void skipsLogForHealthyProbeButKeepsTraceIdAndMdcCleanup(String path)
      throws ServletException, IOException {
    MockHttpServletResponse response = new MockHttpServletResponse();

    filter.doFilter(
        new MockHttpServletRequest("GET", path),
        response,
        (ignoredRequest, ignoredResponse) ->
            assertThat(org.slf4j.MDC.get("traceId")).isNotNull());

    assertThat(logs.list).isEmpty();
    assertThat(response.getHeader(RequestTraceFilter.HEADER)).matches("[0-9a-f-]{36}");
    assertThat(org.slf4j.MDC.get("traceId")).isNull();
  }

  @Test
  void logsFailingProbe() throws ServletException, IOException {
    MockHttpServletResponse response = new MockHttpServletResponse();
    response.setStatus(503);

    filter.doFilter(
        new MockHttpServletRequest("GET", "/actuator/health/readiness"),
        response,
        mock(FilterChain.class));

    assertSingleLog("/actuator/health/readiness", 503);
  }

  @Test
  void logsProbeThatThrowsEvenWhenStatusIsStill200() {
    MockHttpServletResponse response = new MockHttpServletResponse();

    assertThatThrownBy(
            () ->
                filter.doFilter(
                    new MockHttpServletRequest("GET", "/actuator/health"),
                    response,
                    (ignoredRequest, ignoredResponse) -> {
                      throw new ServletException("health failed");
                    }))
        .isInstanceOf(ServletException.class);

    assertSingleLog("/actuator/health", 200);
    assertThat(org.slf4j.MDC.get("traceId")).isNull();
  }

  @ParameterizedTest
  @ValueSource(strings = {"/api/v1/posts", "/actuator/healthx", "/actuator/info"})
  void logsOtherSuccessfulPaths(String path) throws ServletException, IOException {
    filter.doFilter(
        new MockHttpServletRequest("GET", path),
        new MockHttpServletResponse(),
        mock(FilterChain.class));

    assertSingleLog(path, 200);
  }

  private void assertSingleLog(String path, int status) {
    assertThat(logs.list)
        .singleElement()
        .extracting(ILoggingEvent::getFormattedMessage)
        .asString()
        .contains("event=http_request", "path=" + path + " ", "status=" + status + " ");
  }
}
