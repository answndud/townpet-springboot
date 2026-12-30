package com.townpet.trustsafety;

import com.townpet.notification.api.NotificationEvent;
import java.time.Clock;
import java.time.Instant;
import java.util.Collection;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Settles reports and tells each member who reported, once. */
@Component
class ReportReview {
  private final ApplicationEventPublisher events;
  private final Clock clock;

  ReportReview(ApplicationEventPublisher events, Clock clock) {
    this.events = events;
    this.clock = clock;
  }

  @Transactional(propagation = Propagation.MANDATORY)
  void review(Collection<TrustReportEntity> reports, String status, UUID reviewer) {
    Instant now = Instant.now(clock);
    for (TrustReportEntity report : reports) {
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
                  : "살펴보니 운영 원칙에 어긋나는 내용은 아니었습니다. 알려 주셔서 고맙습니다.",
              null));
    }
  }
}
