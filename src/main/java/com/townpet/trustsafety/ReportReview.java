package com.townpet.trustsafety;

import com.townpet.notification.api.NotificationEvent;
import java.time.Clock;
import java.time.Instant;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Settles reports and tells each member who reported, once. Something was done about the target of
 * a reviewed report, so the other open reports about it are settled with it.
 */
@Component
class ReportReview {
  private final ApplicationEventPublisher events;
  private final Clock clock;
  private final TrustReportRepository reports;

  ReportReview(
      ApplicationEventPublisher events, Clock clock, TrustReportRepository reports) {
    this.reports = reports;
    this.events = events;
    this.clock = clock;
  }

  @Transactional(propagation = Propagation.MANDATORY)
  void review(Collection<TrustReportEntity> chosen, String status, UUID reviewer) {
    Instant now = Instant.now(clock);
    Set<TrustReportEntity> settled = new LinkedHashSet<>(chosen);
    if ("REVIEWED".equals(status)) {
      for (TrustReportEntity report : chosen) {
        settled.addAll(
            reports.findByTargetTypeAndTargetIdAndStatus(
                report.getTargetType(), report.getTargetId(), "OPEN"));
      }
    }
    for (TrustReportEntity report : settled) {
      boolean first = "OPEN".equals(report.getStatus());
      report.review(status, reviewer, now);
      UUID reporter = report.getReporterMemberId();
      if (!first || reporter == null) continue;
      events.publishEvent(
          NotificationEvent.fromOperators(
              reporter,
              "신고하신 내용을 확인했습니다",
              "REVIEWED".equals(status)
                  ? "운영 원칙에 따라 처리했습니다. 알려 주셔서 고맙습니다."
                  : "살펴보니 운영 원칙에 어긋나는 내용은 아니었습니다. 알려 주셔서 고맙습니다."));
    }
  }
}
