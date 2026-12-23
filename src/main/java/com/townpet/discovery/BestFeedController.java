package com.townpet.discovery;

import com.townpet.publication.api.PublicationFeed;
import java.time.Instant;
import java.util.List;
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

  BestFeedController(PublicationFeed feed) {
    this.feed = feed;
  }

  @GetMapping
  FeedResponse list(
      @RequestParam(required = false) @Nullable String query,
      @RequestParam(defaultValue = "ALL") String searchField,
      @RequestParam(required = false) @Nullable String cursor,
      @RequestParam(defaultValue = "20") int limit) {
    try {
      PublicationFeed.PopularPage page = feed.popularPage(limit, cursor, query, searchField);
      return new FeedResponse(
          java.util.stream.IntStream.range(0, page.items().size())
              .mapToObj(index -> response(page.items().get(index), index + 1))
              .toList(),
          new PageInfo(page.nextCursor(), page.hasNext()));
    } catch (IllegalArgumentException exception) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid popular feed request");
    }
  }

  private static Response response(PublicationFeed.PopularItem ranked, int rank) {
    PublicationFeed.Item item = ranked.publication();
    return new Response(
        item.id(), item.title(), item.body(), item.createdAt(), ranked.recommendationCount(), rank);
  }

  record FeedResponse(List<Response> items, PageInfo page) {}

  record PageInfo(@Nullable String nextCursor, boolean hasNext) {}

  record Response(
      UUID id, String title, String body, Instant createdAt, long recommendationCount, int rank) {}
}
