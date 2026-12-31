package com.townpet.operations;

import com.townpet.common.UuidV7;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.lang.Nullable;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Pages that broke in the browser of a visitor. The message of an error may repeat what someone
 * wrote, so only its name and its place in our files are taken.
 */
@RestController
class ClientErrorController {
  private final JdbcTemplate jdbc;
  private final PublicIngressRateLimiter rateLimiter;
  private final Clock clock;

  ClientErrorController(JdbcTemplate jdbc, PublicIngressRateLimiter rateLimiter, Clock clock) {
    this.jdbc = jdbc;
    this.rateLimiter = rateLimiter;
    this.clock = clock;
  }

  @PostMapping("/api/v1/client-errors")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void record(@Valid @RequestBody RecordRequest request, HttpServletRequest httpRequest) {
    rateLimiter.requireClientErrorCapacity(httpRequest);
    jdbc.update(
        "INSERT INTO client_error (id, name, route, place, created_at) VALUES (?, ?, ?, ?, ?)",
        UuidV7.randomUuid(),
        request.name(),
        request.route(),
        request.place(),
        Timestamp.from(Instant.now(clock)));
  }

  /** The same error on the same page is one line, the latest first. */
  @GetMapping("/api/admin/client-errors")
  @PreAuthorize("hasRole('MODERATOR')")
  List<ClientError> recent() {
    return jdbc.query(
        "SELECT name, route, place, count(*) AS times, max(created_at) AS last_at"
            + " FROM client_error GROUP BY name, route, place ORDER BY last_at DESC LIMIT 100",
        (rs, row) ->
            new ClientError(
                rs.getString("name"),
                rs.getString("route"),
                rs.getString("place"),
                rs.getLong("times"),
                rs.getTimestamp("last_at").toInstant()));
  }

  record RecordRequest(
      @NotBlank @Pattern(regexp = "[A-Za-z]{1,60}") String name,
      // Without the part after "?", which may hold a secret of a mail link.
      @NotBlank @Size(max = 200) @Pattern(regexp = "/[^?#\\s]*") String route,
      @Nullable @Size(max = 160) @Pattern(regexp = "[A-Za-z0-9._-]+:\\d+:\\d+") String place) {}

  record ClientError(
      String name, String route, @Nullable String place, long times, Instant lastAt) {}
}
