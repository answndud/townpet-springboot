package com.townpet.operations;

import com.townpet.common.ClientAddress;
import com.townpet.common.CurrentMember;
import com.townpet.common.MemberOnly;
import com.townpet.common.MemberOrAnonymousOnly;
import com.townpet.common.RequestRateLimiter;
import com.townpet.notification.api.OperatorAlert;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/corrections")
class CorrectionRequestController {
  private final CorrectionRequestRepository corrections;
  private final Clock clock;
  private final RequestRateLimiter limiter;
  private final ClientAddress clientAddress;
  private final ApplicationEventPublisher events;
  private final TransactionTemplate transaction;

  CorrectionRequestController(CorrectionRequestRepository corrections,
      RequestRateLimiter limiter,
      ClientAddress clientAddress,
      ApplicationEventPublisher events,
      TransactionTemplate transaction,
      Clock clock) {
    this.events = events;
    this.transaction = transaction;
    this.limiter = limiter;
    this.clientAddress = clientAddress;
    this.corrections = corrections;
    this.clock = clock;
  }

  @PostMapping
  @MemberOrAnonymousOnly
  @ResponseStatus(HttpStatus.CREATED)
  Response create(
      @CurrentMember(required = false) @Nullable UUID memberId,
      @Valid @RequestBody Request request,
      HttpServletRequest httpRequest) {
    if (memberId == null) {
      limiter.requireCapacity(
          "guest-inquiry", clientAddress.resolve(httpRequest), 3, Duration.ofHours(1));
    } else {
      limiter.requireCapacity("member-inquiry", memberId.toString(), 10, Duration.ofHours(1));
    }
    CorrectionRequestEntity correction =
        new CorrectionRequestEntity(
            memberId,
            request.kind() == null ? "CORRECTION" : request.kind(),
            request.title(),
            request.body(),
            Instant.now(clock));
    // Members read the answer on the site.
    String replyEmail = request.replyEmail();
    if (memberId == null && replyEmail != null && !replyEmail.isBlank()) {
      correction.replyTo(replyEmail);
    }
    transaction.executeWithoutResult(
        status -> {
          corrections.save(correction);
          events.publishEvent(
              new OperatorAlert(
                  "INQUIRY",
                  "새 문의가 들어왔습니다",
                  "문의·정정 화면에서 확인해 주세요.",
                  "/admin/corrections"));
        });
    return new Response(correction.getId(), correction.getStatus(), correction.getCreatedAt());
  }

  /** What the member sent, with the answers of the operators. */
  @GetMapping("/mine")
  @MemberOnly
  List<Mine> mine(@CurrentMember UUID memberId) {
    return corrections.findTop100ByMemberIdOrderByCreatedAtDescIdDesc(memberId).stream()
        .map(
            correction ->
                new Mine(
                    correction.getId(),
                    correction.getKind(),
                    correction.getTitle(),
                    correction.getBody(),
                    correction.getStatus(),
                    correction.getAnswer(),
                    correction.getCreatedAt()))
        .toList();
  }

  record Mine(
      UUID id,
      String kind,
      String title,
      String body,
      String status,
      @Nullable String answer,
      Instant createdAt) {}

  record Request(
      @Nullable @Pattern(regexp = "CORRECTION|INQUIRY") String kind,
      @NotBlank @Size(max = 120) String title, @NotBlank @Size(max = 2000) String body,
      @Nullable @Email @Size(max = 320) String replyEmail) {}

  record Response(UUID id, String status, Instant createdAt) {}
}
