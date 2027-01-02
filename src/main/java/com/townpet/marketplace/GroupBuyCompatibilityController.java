package com.townpet.marketplace;

import com.townpet.common.CurrentMember;
import java.util.List;
import java.util.UUID;
import org.springframework.lang.Nullable;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Group buys from before they could no longer be posted: a listing has only one buyer. */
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
}
