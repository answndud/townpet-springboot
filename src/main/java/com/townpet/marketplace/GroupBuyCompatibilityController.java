package com.townpet.marketplace;

import com.townpet.common.CurrentMember;
import com.townpet.common.MemberOnly;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.lang.Nullable;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/lounges/breeds/{breedCode}/groupbuys")
class GroupBuyCompatibilityController {
  private final MarketplaceListingController listings;

  GroupBuyCompatibilityController(MarketplaceListingController listings) {
    this.listings = listings;
  }

  @GetMapping
  List<MarketplaceListingController.ListingResponse> list(
      @CurrentMember(required = false) @Nullable UUID currentMemberId) {
    return listings
        .list(MarketplaceListingKind.GROUP_BUY, null, 50, "", "ALL", null, currentMemberId)
        .items();
  }

  @PostMapping
  @MemberOnly
  @ResponseStatus(HttpStatus.CREATED)
  MarketplaceListingController.ListingResponse create(
      @CurrentMember UUID currentMemberId, @Valid @RequestBody Request request) {
    return listings.create(
        currentMemberId,
        new MarketplaceListingController.CreateListingRequest(
            MarketplaceListingKind.GROUP_BUY,
            request.title(),
            request.description(),
            request.priceKrw(),
            null));
  }

  record Request(
      @NotBlank @Size(max = 120) String title,
      @NotBlank @Size(max = 5000) String description,
      @NotNull @Min(0) Long priceKrw) {}
}
