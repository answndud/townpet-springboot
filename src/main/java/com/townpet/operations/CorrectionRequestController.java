package com.townpet.operations;

import com.townpet.common.ClientAddress;
import com.townpet.common.CurrentMember;
import com.townpet.common.MemberOrAnonymousOnly;
import com.townpet.common.RequestRateLimiter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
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

  CorrectionRequestController(CorrectionRequestRepository corrections,
      RequestRateLimiter limiter,
      ClientAddress clientAddress,
      Clock clock) {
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
        corrections.save(
            new CorrectionRequestEntity(
                memberId,
                request.kind() == null ? "CORRECTION" : request.kind(),
                request.title(),
                request.body(),
                Instant.now(clock)));
    return new Response(correction.getId(), correction.getStatus(), correction.getCreatedAt());
  }

  record Request(
      @Nullable @Pattern(regexp = "CORRECTION|INQUIRY") String kind,
      @NotBlank @Size(max = 120) String title, @NotBlank @Size(max = 2000) String body) {}

  record Response(UUID id, String status, Instant createdAt) {}
}
