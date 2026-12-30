package com.townpet.publication;

import com.townpet.common.ClientAddress;
import com.townpet.common.CurrentMember;
import com.townpet.common.RequestRateLimiter;
import com.townpet.publication.api.PublicationAccess;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Duration;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/posts/{publicationId}")
class PublicationMetricsController {
  private final PublicationAccess publications;
  private final JdbcTemplate jdbc;
  private final RequestRateLimiter limiter;
  private final ClientAddress clientAddress;

  PublicationMetricsController(
      PublicationAccess publications,
      JdbcTemplate jdbc,
      RequestRateLimiter limiter,
      ClientAddress clientAddress) {
    this.limiter = limiter;
    this.clientAddress = clientAddress;
    this.publications = publications;
    this.jdbc = jdbc;
  }

  /** A reader counts once a day for each post, however often the page is reloaded. */
  @PostMapping("/view")
  @Transactional
  ViewResponse view(
      @PathVariable UUID publicationId,
      @CurrentMember(required = false) @Nullable UUID memberId,
      HttpServletRequest request) {
    requireVisible(publicationId);
    String reader = memberId == null ? clientAddress.resolve(request) : memberId.toString();
    if (!limiter.acquire("post-view", reader + ":" + publicationId, 1, Duration.ofDays(1))) {
      return stats(publicationId);
    }
    Long viewCount =
        jdbc.queryForObject(
            "INSERT INTO publication_metric (publication_id, view_count) VALUES (?, 1) "
                + "ON CONFLICT (publication_id) DO UPDATE SET view_count = "
                + "publication_metric.view_count + 1 RETURNING view_count",
            Long.class,
            publicationId);
    return new ViewResponse(viewCount == null ? 1 : viewCount);
  }

  @GetMapping("/stats")
  @Transactional(readOnly = true)
  ViewResponse stats(@PathVariable UUID publicationId) {
    requireVisible(publicationId);
    return new ViewResponse(
        jdbc
            .query(
                "SELECT view_count FROM publication_metric WHERE publication_id = ?",
                (rs, rowNum) -> rs.getLong("view_count"),
                publicationId)
            .stream()
            .findFirst()
            .orElse(0L));
  }

  @PostMapping("/share")
  ShareResponse share(@PathVariable UUID publicationId) {
    requireVisible(publicationId);
    return new ShareResponse("/posts/" + publicationId);
  }

  record ViewResponse(long viewCount) {}

  record ShareResponse(String path) {}

  private void requireVisible(UUID publicationId) {
    if (!publications.existsActive(publicationId)) {
      throw new ResponseStatusException(HttpStatus.NOT_FOUND);
    }
  }
}
