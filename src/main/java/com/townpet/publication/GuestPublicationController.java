package com.townpet.publication;

import com.townpet.catalog.api.ValidAnimalCommunityCodes;
import com.townpet.common.ClientAddress;
import com.townpet.common.GuestSender;
import com.townpet.common.GuestSenders;
import com.townpet.common.MemberOrAnonymousOnly;
import com.townpet.common.RequestRateLimiter;
import com.townpet.member.api.PostingGuard;
import com.townpet.publication.api.BodyStyle;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.lang.Nullable;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/guest/posts")
class GuestPublicationController {
  private final PostingGuard guard;
  private final GuestSenders senders;
  private final PublicationService publications;
  private final RequestRateLimiter rateLimiter;
  private final ClientAddress clientAddress;

  GuestPublicationController(
      PublicationService publications,
      RequestRateLimiter rateLimiter,
      ClientAddress clientAddress,
      GuestSenders senders,
      PostingGuard guard) {
    this.senders = senders;
    this.guard = guard;
    this.publications = publications;
    this.rateLimiter = rateLimiter;
    this.clientAddress = clientAddress;
  }

  @PostMapping
  @MemberOrAnonymousOnly
  @ResponseStatus(HttpStatus.CREATED)
  Response create(
      @Valid @RequestBody CreateRequest request,
      HttpServletRequest httpRequest) {
    GuestSender sender = senders.of(httpRequest);
    guard.guestPost(sender, request.title(), request.body());
    requireCapacity(httpRequest, "guest-post-create", 10);
    return response(
        publications.createGuest(
            sender,
            request.password(),
            request.type(),
            request.animalInterestCode(),
            request.title(),
            request.body(),
            request.bodyStyles(),
            request.animalCommunityCodes()));
  }

  @PatchMapping("/{publicationId}")
  @MemberOrAnonymousOnly
  Response edit(
      @PathVariable UUID publicationId,
      @Valid @RequestBody EditRequest request,
      HttpServletRequest httpRequest) {
    guard.guestPost(senders.of(httpRequest), request.title(), request.body());
    requireCapacity(httpRequest, "guest-post-password-check", 20);
    return response(
        publications.editGuest(
            request.password(),
            publicationId,
            request.version(),
            request.title(),
            request.body(),
            request.bodyStyles()));
  }

  @DeleteMapping("/{publicationId}")
  @MemberOrAnonymousOnly
  void delete(
      @PathVariable UUID publicationId,
      @Valid @RequestBody DeleteRequest request,
      HttpServletRequest httpRequest) {
    requireCapacity(httpRequest, "guest-post-password-check", 20);
    publications.deleteGuest(request.password(), publicationId, request.version());
  }

  // Counted per address and not per post: a limit on the post would let anyone lock its writer out.
  private void requireCapacity(HttpServletRequest request, String bucket, int hourlyLimit) {
    String address = clientAddress.resolve(request);
    rateLimiter.requireCapacity("guest-content-ip", address, 120, Duration.ofHours(1));
    rateLimiter.requireCapacity(bucket, address, hourlyLimit, Duration.ofHours(1));
  }

  private static Response response(PublicationEntity publication) {
    return new Response(
        publication.getId(),
        null,
        publication.getTitle(),
        publication.getBody(),
        publication.getBodyStyles(),
        publication.getLifecycle(),
        publication.getCreatedAt(),
        publication.getUpdatedAt(),
        publication.getVersion());
  }

  record CreateRequest(
      @NotBlank @Size(min = 8, max = 72) String password,
      @NotBlank @Size(max = 120) String title,
      @NotBlank @Size(max = 20000) String body,
      @Nullable @Size(max = BodyStyles.MAX_COUNT) List<@NotNull BodyStyle> bodyStyles,
      @Nullable PublicationType type,
      @Nullable @Size(max = 40) String animalInterestCode,
      @Nullable @Size(max = 12) @ValidAnimalCommunityCodes
          Collection<@Size(max = 40) String> animalCommunityCodes) {}

  record EditRequest(
      @NotBlank @Size(min = 8, max = 72) String password,
      @NotBlank @Size(max = 120) String title,
      @NotBlank @Size(max = 20000) String body,
      @Nullable @Size(max = BodyStyles.MAX_COUNT) List<@NotNull BodyStyle> bodyStyles,
      @NotNull @Min(0) Long version) {}

  record DeleteRequest(
      @NotBlank @Size(min = 8, max = 72) String password, @NotNull @Min(0) Long version) {}

  record Response(
      UUID id,
      @Nullable UUID authorId,
      String title,
      String body,
      List<BodyStyle> bodyStyles,
      PublicationLifecycle lifecycle,
      Instant createdAt,
      Instant updatedAt,
      long version) {}
}
