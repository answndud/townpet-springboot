package com.townpet.marketplace;

import com.townpet.catalog.api.Neighborhoods;
import com.townpet.common.CurrentMember;
import com.townpet.common.ItemPage;
import com.townpet.common.MemberOnly;
import com.townpet.media.api.PostPictures;
import com.townpet.member.api.MemberDirectory;
import com.townpet.member.api.PostingGuard;
import com.townpet.relationship.api.BlockDirectory;
import com.townpet.relationship.api.PostBlocks;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.lang.Nullable;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/marketplace/listings")
class MarketplaceListingController {
  private final PostBlocks postBlocks;
  private final PostingGuard guard;
  private final MarketplaceListingService listings;
  private final PostPictures pictures;
  private final MemberDirectory members;
  private final BlockDirectory blocks;
  private final Neighborhoods neighborhoods;

  MarketplaceListingController(
      MarketplaceListingService listings,
      PostPictures pictures,
      MemberDirectory members,
      PostingGuard guard,
      BlockDirectory blocks,
      Neighborhoods neighborhoods,
      PostBlocks postBlocks) {
    this.postBlocks = postBlocks;
    this.neighborhoods = neighborhoods;
    this.blocks = blocks;
    this.members = members;
    this.pictures = pictures;
    this.guard = guard;
    this.listings = listings;
  }

  @PostMapping
  @MemberOnly
  @ResponseStatus(HttpStatus.CREATED)
  ListingResponse create(
      @CurrentMember UUID currentMemberId,
      @Valid @RequestBody CreateListingRequest request) {
    guard.post(currentMemberId, request.title(), request.description());
    neighborhoods.requireKnown(request.neighborhoodId());
    try {
      return toResponse(
          listings.create(
              currentMemberId,
              request.kind(),
              request.title(),
              request.description(),
              request.priceKrw(),
              request.neighborhoodId()));
    } catch (org.springframework.dao.DataIntegrityViolationException exception) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid listing price policy");
    }
  }

  @GetMapping
  ItemPage<ListingResponse> list(
      @RequestParam(required = false) @Nullable MarketplaceListingKind kind,
      @RequestParam(required = false) @Nullable UUID neighborhoodId,
      @RequestParam(defaultValue = "20") int limit,
      @RequestParam(defaultValue = "") String q,
      @RequestParam(defaultValue = "ALL") String searchField,
      @RequestParam(required = false) @Nullable String cursor,
      @CurrentMember(required = false) @Nullable UUID viewer) {
    if (q.length() > 120 || !Set.of("ALL", "TITLE", "BODY").contains(searchField)) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid search filter");
    }
    return listings
        .listAvailable(
            Optional.ofNullable(kind),
            neighborhoodId,
            q.trim(),
            searchField,
            viewer == null ? Set.of() : blocks.blockedMemberIds(viewer),
            cursor,
            limit)
        .convert(this::responses);
  }

  private List<ListingResponse> responses(List<MarketplaceListingService.ListingView> found) {
    Map<UUID, String> images =
        pictures.addresses(found.stream().map(MarketplaceListingService.ListingView::id).toList());
    Map<UUID, String> nicknames =
        members.nicknames(
            found.stream()
                .map(MarketplaceListingService.ListingView::ownerMemberId)
                .distinct()
                .toList());
    Map<UUID, String> places =
        neighborhoods.names(
            found.stream().map(MarketplaceListingService.ListingView::neighborhoodId).toList());
    return found.stream()
        .map(listing -> toResponse(listing, images.get(listing.id()), nicknames, places))
        .toList();
  }

  @GetMapping("/{listingId}")
  ListingResponse get(
      @PathVariable UUID listingId,
      @CurrentMember(required = false) @Nullable UUID currentMemberId) {
    if (postBlocks.hides("MARKETPLACE", listingId, currentMemberId)) {
      throw new ResponseStatusException(HttpStatus.NOT_FOUND);
    }
    return listings
        .find(listingId, currentMemberId)
        .map(
            listing ->
                toResponse(listing)
                    .forViewer(
                        currentMemberId != null
                            && currentMemberId.equals(listing.buyerMemberId())))
        .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
  }

  /** For the seller, who can keep the listing for one of them. */
  @GetMapping("/{listingId}/possible-buyers")
  @MemberOnly
  List<PossibleBuyer> possibleBuyers(
      @CurrentMember UUID currentMemberId, @PathVariable UUID listingId) {
    List<UUID> found = listings.possibleBuyers(currentMemberId, listingId);
    Map<UUID, String> nicknames = members.nicknames(found);
    return found.stream()
        .map(member -> new PossibleBuyer(member, nicknames.getOrDefault(member, "회원")))
        .toList();
  }

  /** For the member a listing is reserved for, who no longer wants it. */
  @DeleteMapping("/{listingId}/reservation")
  @MemberOnly
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void withdraw(@CurrentMember UUID currentMemberId, @PathVariable UUID listingId) {
    listings.withdraw(currentMemberId, listingId);
  }

  @org.springframework.web.bind.annotation.PatchMapping("/{listingId}/status")
  @MemberOnly
  ListingResponse changeStatus(
      @CurrentMember UUID currentMemberId,
      @PathVariable UUID listingId,
      @Valid @RequestBody ChangeStatusRequest request) {
    return toResponse(
        listings.changeStatus(
            currentMemberId,
            listingId,
            request.status(),
            request.buyerMemberId(),
            request.version()));
  }

  @org.springframework.web.bind.annotation.PatchMapping("/{listingId}")
  @MemberOnly
  ListingResponse update(
      @CurrentMember UUID currentMemberId,
      @PathVariable UUID listingId,
      @Valid @RequestBody UpdateListingRequest request) {
    guard.edit(currentMemberId, request.title(), request.description());
    neighborhoods.requireKnown(request.neighborhoodId());
    return toResponse(
        listings.update(
            currentMemberId,
            listingId,
            request.title(),
            request.description(),
            request.priceKrw(),
            request.neighborhoodId(),
            request.version()));
  }

  private ListingResponse toResponse(MarketplaceListingService.ListingView listing) {
    return toResponse(
        listing,
        null,
        members.nicknames(List.of(listing.ownerMemberId())),
        neighborhoods.names(Collections.singletonList(listing.neighborhoodId())));
  }

  private static ListingResponse toResponse(
      MarketplaceListingService.ListingView listing,
      @Nullable String imageUrl,
      Map<UUID, String> nicknames,
      Map<UUID, String> places) {
    return new ListingResponse(
        listing.id(),
        listing.ownerMemberId(),
        listing.kind(),
        listing.status(),
        listing.title(),
        listing.description(),
        listing.priceKrw(),
        listing.createdAt(),
        listing.updatedAt(),
        listing.version(),
        imageUrl,
        nicknames.getOrDefault(listing.ownerMemberId(), "회원"),
        listing.neighborhoodId(),
        listing.neighborhoodId() == null ? null : places.get(listing.neighborhoodId()),
        false);
  }

  record CreateListingRequest(
      @NotNull MarketplaceListingKind kind,
      @NotBlank @Size(max = 120) String title,
      @NotBlank @Size(max = 5000) String description,
      @Min(0) Long priceKrw,
      @Nullable UUID neighborhoodId) {}

  record ChangeStatusRequest(
      @NotNull MarketplaceListingStatus status,
      @Nullable UUID buyerMemberId,
      @Min(0) long version) {}

  record PossibleBuyer(UUID id, String nickname) {}

  record UpdateListingRequest(
      @NotBlank @Size(max = 120) String title,
      @NotBlank @Size(max = 5000) String description,
      @Min(0) Long priceKrw,
      @Nullable UUID neighborhoodId,
      @Min(0) long version) {}

  record ListingResponse(
      UUID id,
      UUID ownerMemberId,
      MarketplaceListingKind kind,
      MarketplaceListingStatus status,
      String title,
      String description,
      Long priceKrw,
      Instant createdAt,
      Instant updatedAt,
      long version,
      @Nullable String imageUrl,
      String authorNickname,
      @Nullable UUID neighborhoodId,
      @Nullable String neighborhoodName,
      boolean viewerIsBuyer) {
    ListingResponse forViewer(boolean buyer) {
      return new ListingResponse(
          id,
          ownerMemberId,
          kind,
          status,
          title,
          description,
          priceKrw,
          createdAt,
          updatedAt,
          version,
          imageUrl,
          authorNickname,
          neighborhoodId,
          neighborhoodName,
          buyer);
    }
  }
}
