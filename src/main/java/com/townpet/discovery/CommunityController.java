package com.townpet.discovery;

import com.townpet.catalog.api.AnimalInterestCatalog;
import com.townpet.common.CurrentMember;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;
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
@RequestMapping("/api/v1/communities")
class CommunityController {
  private static final Map<String, String> BOARD_TYPES =
      Map.ofEntries(
          Map.entry("free", "FREE_BOARD"),
          Map.entry("questions", "QA_QUESTION"),
          Map.entry("adoption", "ADOPTION"),
          Map.entry("lost-found", "LOST_FOUND"),
          Map.entry("hospital-reviews", "HOSPITAL_REVIEW"),
          Map.entry("gatherings", "GATHERING"),
          Map.entry("marketplace", "MARKETPLACE"),
          Map.entry("care", "CARE_REQUEST"),
          Map.entry("volunteer", "VOLUNTEER"),
          Map.entry("showcase", "PET_SHOWCASE"),
          Map.entry("product-reviews", "PRODUCT_REVIEW"));
  private static final Set<String> ANIMAL_BOARD_CODES =
      Set.of("all", "free", "questions", "showcase", "product-reviews");
  /** Every kind of review that a post can be; the board of an animal shows them together. */
  private static final Set<String> REVIEW_TYPES =
      Set.of("PRODUCT_REVIEW", "FOOD_REVIEW", "PLACE_REVIEW", "GROOMING_REVIEW");
  private static final Set<String> ANIMAL_BOARD_TYPES =
      Stream.concat(
              Stream.of("FREE_BOARD", "QA_QUESTION", "PET_SHOWCASE"), REVIEW_TYPES.stream())
          .collect(Collectors.toUnmodifiableSet());
  private final CommunityFeed feed;
  private final FeedItemDetails details;

  CommunityController(CommunityFeed feed, FeedItemDetails details) {
    this.feed = feed;
    this.details = details;
  }

  @GetMapping("/{animalCode}/feed")
  CommunityFeedResponse list(
      @PathVariable String animalCode,
      @CurrentMember(required = false) @Nullable UUID currentMemberId,
      @RequestParam(defaultValue = "all") String board,
      @RequestParam(required = false) @Size(max = 512) @Nullable String cursor,
      @RequestParam(defaultValue = "20") @Min(1) @Max(50) int limit,
      @RequestParam(required = false) @Size(max = 80) @Nullable String query,
      @RequestParam(defaultValue = "ALL") @Size(max = 10) String searchField,
      @RequestParam(defaultValue = "LATEST") @Size(max = 10) String sort,
      @RequestParam(required = false) LocalDate from,
      @RequestParam(required = false) LocalDate to) {
    String normalizedAnimal = normalizeAnimalCode(animalCode);
    String normalizedBoard = normalizeBoard(board);
    if (!ANIMAL_BOARD_CODES.contains(normalizedBoard)) {
      throw new ResponseStatusException(
          HttpStatus.NOT_FOUND, "Common boards are not nested under an animal board");
    }
    if (from != null && to != null && to.isBefore(from)) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid feed date range");
    }
    boolean popular = normalizeSort(sort);
    try {
      Instant fromInstant = from == null ? null : FeedDates.startOf(from);
      Instant toInstant = to == null ? null : FeedDates.endOf(to);
      CommunityFeed.Page page;
      if ("all".equals(normalizedAnimal)) {
        page =
            popular
                ? feed.listPopular(
                    currentMemberId,
                    currentMemberId != null,
                    cursor,
                    limit,
                    query,
                    searchField,
                    fromInstant,
                    toInstant,
                    boardTypes(normalizedBoard))
                : feed.list(
                    currentMemberId,
                    currentMemberId != null,
                    cursor,
                    limit,
                    query,
                    searchField,
                    fromInstant,
                    toInstant,
                    null,
                    boardTypes(normalizedBoard));
      } else {
        String normalizedAnimalCode = normalizedAnimal.toUpperCase(java.util.Locale.ROOT);
        page =
            popular
                ? feed.listPopularCommunity(
                    currentMemberId,
                    currentMemberId != null,
                    normalizedAnimalCode,
                    boardTypes(normalizedBoard),
                    cursor,
                    limit,
                    query,
                    searchField,
                    fromInstant,
                    toInstant)
                : feed.listCommunity(
                    currentMemberId,
                    currentMemberId != null,
                    normalizedAnimalCode,
                    boardTypes(normalizedBoard),
                    cursor,
                    limit,
                    query,
                    searchField,
                    fromInstant,
                    toInstant);
      }
      FeedItemDetails.Lookup lookup = details.load(page.items());
      return new CommunityFeedResponse(
          page.items().stream().map(item -> toResponse(item, lookup)).toList(),
          new PageInfo(page.nextCursor(), page.hasNext()),
          normalizedAnimal,
          normalizedBoard);
    } catch (IllegalArgumentException exception) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid community feed request");
    }
  }

  private static String normalizeAnimalCode(String raw) {
    String code = raw.trim().toUpperCase(java.util.Locale.ROOT);
    if (!code.equals("ALL") && !AnimalInterestCatalog.codes().contains(code)) {
      throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Unknown animal community");
    }
    return code.toLowerCase(java.util.Locale.ROOT);
  }

  private static String normalizeBoard(String raw) {
    String board = raw.trim().toLowerCase(java.util.Locale.ROOT);
    if (!board.equals("all") && !BOARD_TYPES.containsKey(board)) {
      throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Unknown community board");
    }
    return board;
  }

  private static boolean normalizeSort(String raw) {
    if (raw.equalsIgnoreCase("LATEST")) return false;
    if (raw.equalsIgnoreCase("POPULAR")) return true;
    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown community feed sort");
  }

  private static Set<String> boardTypes(String board) {
    if ("all".equals(board)) return ANIMAL_BOARD_TYPES;
    return "product-reviews".equals(board) ? REVIEW_TYPES : Set.of(BOARD_TYPES.get(board));
  }

  private static FeedItemResponse toResponse(
      CommunityFeed.Item item, FeedItemDetails.Lookup lookup) {
    return new FeedItemResponse(
        item.sourceId(),
        item.itemKind(),
        item.itemType(),
        item.title(),
        item.summary(),
        item.authorId(),
        lookup.nickname(item),
        item.neighborhoodId(),
        item.animalInterestCode(),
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

  record CommunityFeedResponse(
      List<FeedItemResponse> items, PageInfo page, String animalCode, String board) {}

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
      @Nullable String animalCode,
      String status,
      String lifecycle,
      Instant createdAt,
      Instant updatedAt,
      long version,
      @Nullable String href,
      @Nullable Long recommendationCount,
      @Nullable Long commentCount,
      @Nullable Long viewCount,
      @Nullable String imageUrl) {}
}
