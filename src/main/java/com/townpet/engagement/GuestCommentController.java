package com.townpet.engagement;

import com.townpet.common.ClientAddress;
import com.townpet.common.GuestSender;
import com.townpet.common.GuestSenders;
import com.townpet.common.MemberOrAnonymousOnly;
import com.townpet.common.RequestRateLimiter;
import com.townpet.member.api.PostingGuard;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.lang.Nullable;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

@RestController
@RequestMapping({
  "/api/guest/posts/{publicationId}/comments",
  "/api/guest/contents/{kind}/{publicationId}/comments"
})
class GuestCommentController {
  private final CommentService comments;
  private final RequestRateLimiter rateLimiter;
  private final ClientAddress clientAddress;
  private final PostingGuard guard;
  private final GuestSenders senders;

  GuestCommentController(
      CommentService comments, RequestRateLimiter rateLimiter, ClientAddress clientAddress,
      GuestSenders senders, PostingGuard guard) {
    this.senders = senders;
    this.comments = comments;
    this.rateLimiter = rateLimiter;
    this.clientAddress = clientAddress;
    this.guard = guard;
  }

  @PostMapping
  @MemberOrAnonymousOnly
  @ResponseStatus(HttpStatus.CREATED)
  Response create(
      @PathVariable(required = false) @Nullable String kind,
      @PathVariable UUID publicationId,
      @Valid @RequestBody CreateRequest request,
      HttpServletRequest httpRequest) {
    GuestSender sender = senders.of(httpRequest);
    guard.guestComment(sender, request.body());
    rateLimiter.requireCapacity(
        "guest-content-ip", clientAddress.resolve(httpRequest), 120, Duration.ofHours(1));
    rateLimiter.requireCapacity(
        "guest-comment-create", clientAddress.resolve(httpRequest), 30, Duration.ofHours(1));
    rateLimiter.requireCapacity(
        "guest-comment-post",
        clientAddress.resolve(httpRequest) + ":" + publicationId,
        5,
        Duration.ofMinutes(10));
    rateLimiter.requireCapacity(
        "guest-comment-repeat",
        clientAddress.resolve(httpRequest) + ":" + publicationId + ":" + normalizeForDuplicateCheck(request.body()),
        1,
        Duration.ofMinutes(10));
    return response(
        comments.createGuest(
            sender,
            request.password(),
            new CommentTarget(kind, publicationId),
            request.parentCommentId(),
            request.body()));
  }

  @DeleteMapping("/{commentId}")
  @MemberOrAnonymousOnly
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void delete(
      @PathVariable(required = false) @Nullable String kind,
      @PathVariable UUID publicationId,
      @PathVariable UUID commentId,
      @Valid @RequestBody DeleteRequest request,
      HttpServletRequest httpRequest) {
    rateLimiter.requireCapacity(
        "guest-content-ip", clientAddress.resolve(httpRequest), 120, Duration.ofHours(1));
    rateLimiter.requireCapacity("guest-comment-password-check", clientAddress.resolve(httpRequest), 20, Duration.ofHours(1));
    comments.deleteGuest(request.password(), new CommentTarget(kind, publicationId), commentId, request.version());
  }

  @PatchMapping("/{commentId}")
  @MemberOrAnonymousOnly
  Response edit(
      @PathVariable(required = false) @Nullable String kind,
      @PathVariable UUID publicationId,
      @PathVariable UUID commentId,
      @Valid @RequestBody EditRequest request,
      HttpServletRequest httpRequest) {
    guard.guestComment(senders.of(httpRequest), request.body());
    rateLimiter.requireCapacity("guest-content-ip", clientAddress.resolve(httpRequest), 120, Duration.ofHours(1));
    rateLimiter.requireCapacity("guest-comment-password-check", clientAddress.resolve(httpRequest), 20, Duration.ofHours(1));
    return response(comments.editGuest(request.password(), new CommentTarget(kind, publicationId), commentId, request.version(), request.body()));
  }

  private static Response response(CommentEntity comment) {
    return new Response(
        comment.getId(),
        comment.getPublicationId(),
        null,
        CommentAuthorType.GUEST,
        comment.getParentCommentId(),
        comment.getBody(),
        comment.getLifecycle(),
        comment.getCreatedAt(),
        comment.getUpdatedAt(),
        comment.getVersion());
  }

  private static String normalizeForDuplicateCheck(String body) {
    return body.strip().replaceAll("\\s+", " ").toLowerCase(java.util.Locale.ROOT);
  }

  record CreateRequest(
      @NotBlank @Size(min = 8, max = 72) String password,
      @NotBlank @Size(max = 5000) String body,
      @Nullable UUID parentCommentId) {}

  record DeleteRequest(@NotBlank @Size(min = 8, max = 72) String password, @NotNull @Min(0) Long version) {}

  record EditRequest(
      @NotBlank @Size(min = 8, max = 72) String password,
      @NotNull @Min(0) Long version,
      @NotBlank @Size(max = 5000) String body) {}

  record Response(
      UUID id,
      @Nullable UUID publicationId,
      @Nullable UUID authorId,
      CommentAuthorType authorType,
      @Nullable UUID parentCommentId,
      String body,
      CommentLifecycle lifecycle,
      Instant createdAt,
      Instant updatedAt,
      long version) {}
}
