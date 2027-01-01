package com.townpet.operations;

import com.townpet.common.UuidV7;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.Clock;
import java.time.Instant;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
class WebVitalMetricController {
  private final WebVitalMetricRepository metrics;
  private final Clock clock;
  private final PublicIngressRateLimiter rateLimiter;

  WebVitalMetricController(WebVitalMetricRepository metrics, PublicIngressRateLimiter rateLimiter,
      Clock clock) {
    this.metrics = metrics;
    this.rateLimiter = rateLimiter;
    this.clock = clock;
  }

  @PostMapping({"/api/v1/operations/web-vitals", "/api/metrics/web-vitals"})
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void record(@Valid @RequestBody RecordRequest request, HttpServletRequest httpRequest) {
    rateLimiter.requireStatisticsCapacity(httpRequest);
    metrics.save(
        new WebVitalMetricEntity(
            UuidV7.randomUuid(), request.metricName(), request.metricValue(), request.route(), Instant.now(clock)));
  }

  @GetMapping({"/api/v1/operations/web-vitals/summary", "/api/ops/web-vitals/summary"})
  @PreAuthorize("hasRole('MODERATOR')")
  Summary summary() {
    return new Summary(
        metrics.summarizeLatest1000().stream()
            .map(
                metric ->
                    new MetricSummary(
                        metric.getMetricName(),
                        metric.getCount(),
                        metric.getAverage(),
                        metric.getMax()))
            .toList());
  }

  record RecordRequest(
      @NotBlank @Pattern(regexp = "LCP|CLS|INP|FCP|TTFB") String metricName,
      @DecimalMin("0.0") @DecimalMax("600000.0") double metricValue,
      @NotBlank @Size(max = 200) String route) {}

  record Summary(List<MetricSummary> metrics) {}

  record MetricSummary(String metricName, long count, double average, double max) {}
}
