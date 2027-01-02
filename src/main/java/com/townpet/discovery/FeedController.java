package com.townpet.discovery;

import com.townpet.catalog.api.Neighborhoods;
import com.townpet.common.CurrentMember;
import com.townpet.common.MemberOnly;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.lang.Nullable;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@Validated
@RestController
@RequestMapping("/api/v1/discovery")
class FeedController {
  private final CommunityFeed feed;
  private final FeedItemDetails details;
  private final Neighborhoods neighborhoods;

  FeedController(CommunityFeed feed, FeedItemDetails details, Neighborhoods neighborhoods) {
    this.neighborhoods = neighborhoods;
    this.feed = feed;
    this.details = details;
  }

  @GetMapping
  FeedResponse list(
      @CurrentMember(required = false) @Nullable UUID currentMemberId,
      @RequestParam(required = false) @Size(max = 512) @Nullable String cursor,
      @RequestParam(defaultValue = "20") @Min(1) @Max(50) int limit,
      @RequestParam(defaultValue = "ALL") @Size(max = 10) String searchField,
      @RequestParam(required = false) @Size(max = 512) @Nullable String animals,
      @RequestParam(required = false) @Size(max = 409) @Nullable String type,
      @RequestParam(required = false) LocalDate from,
      @RequestParam(required = false) LocalDate to) {
    return listFeed(currentMemberId, cursor, limit, null, searchField, animals, type, from, to);
  }

  @GetMapping(params = "query")
  FeedResponse list(
      @CurrentMember(required = false) @Nullable UUID currentMemberId,
      @RequestParam(required = false) @Size(max = 512) @Nullable String cursor,
      @RequestParam(defaultValue = "20") @Min(1) @Max(50) int limit,
      @RequestParam @Size(max = 80) String query,
      @RequestParam(defaultValue = "ALL") @Size(max = 10) String searchField,
      @RequestParam(required = false) @Size(max = 512) @Nullable String animals,
      @RequestParam(required = false) @Size(max = 409) @Nullable String type,
      @RequestParam(required = false) @Nullable LocalDate from,
      @RequestParam(required = false) @Nullable LocalDate to) {
    return listFeed(currentMemberId, cursor, limit, query, searchField, animals, type, from, to);
  }

  @GetMapping("/following")
  @MemberOnly
  FeedResponse following(
      @CurrentMember UUID currentMemberId,
      @RequestParam(required = false) @Size(max = 512) @Nullable String cursor,
      @RequestParam(defaultValue = "20") @Min(1) @Max(50) int limit) {
    try {
      return response(feed.listFollowing(currentMemberId, cursor, limit));
    } catch (IllegalArgumentException exception) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid feed cursor");
    }
  }

  @GetMapping("/neighborhoods/{neighborhoodId}")
  FeedResponse neighborhood(
      @PathVariable UUID neighborhoodId,
      @CurrentMember(required = false) @Nullable UUID currentMemberId,
      @RequestParam(required = false) @Size(max = 512) @Nullable String cursor,
      @RequestParam(defaultValue = "20") @Min(1) @Max(50) int limit) {
    String name = neighborhoods.names(List.of(neighborhoodId)).get(neighborhoodId);
    if (name == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
    try {
      return response(
          feed.listTown(
              currentMemberId, CommunityFeedQuery.Town.of(neighborhoodId, name), cursor, limit));
    } catch (IllegalArgumentException exception) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid feed cursor");
    }
  }

  private FeedResponse response(CommunityFeed.Page page) {
    FeedItemDetails.Lookup lookup = details.load(page.items());
    return new FeedResponse(
        page.items().stream()
            .map(item -> toResponse(item, item.animalInterestCode(), lookup))
            .toList(),
        new PageInfo(page.nextCursor(), page.hasNext()));
  }

  private FeedResponse listFeed(
      @CurrentMember(required = false) @Nullable UUID currentMemberId,
      @Nullable String cursor,
      int limit,
      @Nullable String query,
      String searchField,
      @Nullable String animals,
      @Nullable String type,
      @Nullable LocalDate from,
      @Nullable LocalDate to) {
    if (from != null && to != null && to.isBefore(from)) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid feed date range");
    }
    try {
      CommunityFeed.Page page =
          feed.list(
              currentMemberId,
              currentMemberId != null,
              cursor,
              limit,
              query,
              searchField,
              from == null ? null : FeedDates.startOf(from),
              to == null ? null : FeedDates.endOf(to),
              parseAnimals(animals),
              parseTypes(type));
      return response(page);
    } catch (IllegalArgumentException exception) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid feed cursor");
    }
  }

  static FeedItemResponse toResponse(
      CommunityFeed.Item item,
      @Nullable String animalInterestCode,
      FeedItemDetails.Lookup lookup) {
    return new FeedItemResponse(
        item.sourceId(),
        item.itemKind(),
        item.itemType(),
        item.title(),
        item.summary(),
        item.authorId(),
        lookup.nickname(item),
        item.neighborhoodId(),
        animalInterestCode,
        item.status(),
        item.status(),
        item.createdAt(),
        item.updatedAt(),
        0L,
        item.targetPath(),
        lookup.likes(item),
        lookup.comments(item),
        lookup.views(item),
        lookup.picture(item));
  }

  record FeedResponse(List<FeedItemResponse> items, PageInfo page) {}

  record PageInfo(@Nullable String nextCursor, boolean hasNext) {}

  record FeedItemResponse(
      UUID id,
      String kind,
      String type,
      String title,
      String body,
      @Nullable UUID authorId,
      @Nullable String authorNickname,
      @Nullable UUID neighborhoodId,
      @Nullable String animalInterestCode,
      String status,
      String lifecycle,
      Instant createdAt,
      Instant updatedAt,
      long version,
      @Nullable String href,
      @Nullable Long recommendationCount,
      @Nullable Long commentCount,
      @Nullable Long viewCount,
      @Nullable String imageUrl) {
    FeedItemResponse(
        UUID id,
        String kind,
        String type,
        String title,
        String body,
        @Nullable UUID authorId,
        @Nullable UUID neighborhoodId,
        String lifecycle,
        Instant createdAt,
        Instant updatedAt,
        long version) {
      this(
          id,
          kind,
          type,
          title,
          body,
          authorId,
          null,
          neighborhoodId,
          null,
          lifecycle,
          lifecycle,
          createdAt,
          updatedAt,
          version,
          null,
          null,
          null,
          null,
          null);
    }
  }

  @Nullable
  private static Set<String> parseAnimals(@Nullable String raw) {
    if (raw == null) return null;
    if (raw.isBlank()) return Set.of();
    return java.util.Arrays.stream(raw.split(","))
        .map(String::trim)
        .filter(value -> !value.isEmpty())
        .peek(
            value -> {
              if (!value.matches("[A-Z0-9_]{1,40}")) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid animal filter");
              }
            })
        .collect(Collectors.toUnmodifiableSet());
  }

  @Nullable
  private static Set<String> parseTypes(@Nullable String raw) {
    if (raw == null || raw.isBlank()) return null;
    if (!raw.matches("[A-Z0-9_]{1,40}(,[A-Z0-9_]{1,40}){0,9}")) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid publication type filter");
    }
    return java.util.Arrays.stream(raw.split(",")).collect(Collectors.toUnmodifiableSet());
  }
}
