package com.townpet.operations;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import com.townpet.support.PostgresTestContainer;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

@SpringBootTest
@ActiveProfiles("test")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@Tag("integration")
class WebVitalSummaryTest {
  @DynamicPropertySource
  static void databaseProperties(DynamicPropertyRegistry registry) {
    PostgresTestContainer.register(registry);
  }

  @Autowired JdbcTemplate jdbc;
  @Autowired WebVitalMetricRepository metrics;

  @Test
  void summarizesEachMetricOnItsOwn() {
    insert("LCP", 1000);
    insert("LCP", 3000);
    insert("CLS", 0.5);

    assertThat(metrics.summarizeLatest1000())
        .extracting(
            WebVitalMetricRepository.MetricSummary::getMetricName,
            WebVitalMetricRepository.MetricSummary::getCount,
            WebVitalMetricRepository.MetricSummary::getAverage,
            WebVitalMetricRepository.MetricSummary::getMax)
        .containsExactly(tuple("CLS", 1L, 0.5, 0.5), tuple("LCP", 2L, 2000.0, 3000.0));
  }

  private void insert(String name, double value) {
    jdbc.update(
        "INSERT INTO web_vital_metric (id, metric_name, metric_value, route, observed_at)"
            + " VALUES (?, ?, ?, '/', CURRENT_TIMESTAMP)",
        UUID.randomUUID(),
        name,
        value);
  }
}
