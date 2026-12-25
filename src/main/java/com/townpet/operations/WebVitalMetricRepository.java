package com.townpet.operations;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

interface WebVitalMetricRepository extends JpaRepository<WebVitalMetricEntity, UUID> {
  /** Metrics have different units (LCP in milliseconds, CLS without one), so each is on its own. */
  @Query(
      nativeQuery = true,
      value =
          "SELECT metric_name AS metricName, COUNT(*) AS count, AVG(metric_value) AS average,"
              + " MAX(metric_value) AS max FROM (SELECT metric_name, metric_value"
              + " FROM web_vital_metric ORDER BY observed_at DESC LIMIT 1000) recent"
              + " GROUP BY metric_name ORDER BY metric_name")
  List<MetricSummary> summarizeLatest1000();

  interface MetricSummary {
    String getMetricName();

    long getCount();

    double getAverage();

    double getMax();
  }
}
