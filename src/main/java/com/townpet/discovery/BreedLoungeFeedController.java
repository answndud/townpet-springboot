package com.townpet.discovery;

import com.townpet.catalog.api.BreedNames;
import com.townpet.common.CurrentMember;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.lang.Nullable;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** Posts store no breed, so a lounge is a discovery search for the breed's name. */
@Validated
@RestController
@RequestMapping("/api/lounges/breeds/{breedCode}/posts")
class BreedLoungeFeedController {
  private final FeedController discovery;
  private final BreedNames breeds;

  BreedLoungeFeedController(FeedController discovery, BreedNames breeds) {
    this.discovery = discovery;
    this.breeds = breeds;
  }

  @GetMapping
  FeedController.FeedResponse list(
      @PathVariable String breedCode,
      @CurrentMember(required = false) @Nullable UUID currentMemberId,
      @RequestParam(required = false) @Size(max = 512) @Nullable String cursor,
      @RequestParam(defaultValue = "20") @Min(1) @Max(50) int limit) {
    String breedName =
        breeds
            .findName(breedCode)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    return discovery.list(
        currentMemberId, cursor, limit, breedName, "ALL", null, null, null, null);
  }
}
