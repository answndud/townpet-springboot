package com.townpet.identity;

import com.townpet.common.CurrentMember;
import com.townpet.common.MemberOnly;
import com.townpet.common.RequestRateLimiter;
import com.townpet.member.api.MemberDeparture.OpenActivity;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth/account-deletion")
class AccountDeletionController {
  private final AccountDeletionService deletions;
  private final RequestRateLimiter rateLimiter;

  AccountDeletionController(AccountDeletionService deletions, RequestRateLimiter rateLimiter) {
    this.deletions = deletions;
    this.rateLimiter = rateLimiter;
  }

  /** What the member has to end before the account can be deleted. */
  @GetMapping
  @MemberOnly
  OpenActivitiesResponse openActivities(@CurrentMember UUID memberId) {
    return new OpenActivitiesResponse(deletions.openActivities(memberId));
  }

  @PostMapping
  @MemberOnly
  ResponseEntity<Void> delete(
      @CurrentMember UUID memberId,
      @Valid @RequestBody AccountDeletionRequest request,
      HttpServletRequest httpRequest) {
    rateLimiter.requireCapacity(
        "account-deletion", memberId.toString(), 10, Duration.ofMinutes(15));
    deletions.delete(memberId, request.password());
    SecurityContextHolder.clearContext();
    HttpSession session = httpRequest.getSession(false);
    if (session != null) session.invalidate();
    return ResponseEntity.noContent().build();
  }

  record AccountDeletionRequest(@NotBlank @Size(max = 72) String password) {}

  record OpenActivitiesResponse(List<OpenActivity> openActivities) {}
}
