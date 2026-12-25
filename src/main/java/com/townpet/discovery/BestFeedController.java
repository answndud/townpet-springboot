package com.townpet.discovery;

import com.townpet.common.CurrentMember;
import com.townpet.publication.api.PublicationFeed;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.lang.Nullable;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/discovery/popular")
class BestFeedController {
  private final PublicationFeed feed;
  private final FeedItemDetails details;

  BestFeedController(PublicationFeed feed, FeedItemDetails details) {
    this.feed = feed;
    this.details = details;
  }

  @GetMapping
  FeedResponse list(
      @CurrentMember(required = false) @Nullable UUID currentMemberId,
      @RequestParam(required = false) @Nullable String query,
      @RequestParam(defaultValue = "ALL") String searchField,
      @RequestParam(required = false) @Nullable String cursor,
      @RequestParam(defaultValue = "20") int limit) {
    try {
      PublicationFeed.PopularPage page =
          feed.popularPage(currentMemberId, limit, cursor, query, searchField);
      Map<UUID, FeedItemDetails.Counts> counts =
          details.counts(page.items().stream().map(item -> item.publication().id()).toList());
      return new FeedResponse(
          java.util.stream.IntStream.range(0, page.items().size())
              .mapToObj(index -> response(page.items().get(index), index + 1, counts))
              .toList(),
          new PageInfo(page.nextCursor(), page.hasNext()));
    } catch (IllegalArgumentException exception) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid popular feed request");
    }
  }

  private static Response response(
      PublicationFeed.PopularItem ranked, int rank, Map<UUID, FeedItemDetails.Counts> counts) {
    PublicationFeed.Item item = ranked.publication();
    FeedItemDetails.Counts found = counts.get(item.id());
    return new Response(
        item.id(),
        item.type(),
        item.animalInterestCode(),
        item.title(),
        item.body(),
        item.createdAt(),
        ranked.recommendationCount(),
        found == null ? 0 : found.comments(),
        rank);
  }

  record FeedResponse(List<Response> items, PageInfo page) {}

  record PageInfo(@Nullable String nextCursor, boolean hasNext) {}

  record Response(
      UUID id,
      String type,
      @Nullable String animalInterestCode,
      String title,
      String body,
      Instant createdAt,
      long recommendationCount,
      long commentCount,
      int rank) {}
}
