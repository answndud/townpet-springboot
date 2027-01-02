package com.townpet.discovery;

import com.townpet.common.CurrentMember;
import com.townpet.publication.api.PublicationFeed;
import java.time.Instant;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;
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
  /** A short list is topped up to this many posts from the newest ones. */
  private static final int TOPPED_UP = 10;

  private static final int NEWEST = 50;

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
      @RequestParam(defaultValue = "20") int limit,
      @RequestParam(defaultValue = "false") boolean fill) {
    try {
      PublicationFeed.PopularPage page =
          feed.popularPage(currentMemberId, limit, cursor, query, searchField);
      boolean wholeList = cursor == null && !page.hasNext() && (query == null || query.isBlank());
      List<PublicationFeed.PopularItem> items =
          fill && wholeList
              ? topUp(page.items(), currentMemberId, Math.min(limit, TOPPED_UP))
              : page.items();
      Map<UUID, FeedItemDetails.Counts> counts =
          details.counts(items.stream().map(item -> item.publication().id()).toList());
      return new FeedResponse(
          java.util.stream.IntStream.range(0, items.size())
              .mapToObj(index -> response(items.get(index), index + 1, counts))
              .toList(),
          new PageInfo(page.nextCursor(), page.hasNext()));
    } catch (IllegalArgumentException exception) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid popular feed request");
    }
  }

  /** Adds the newest posts that drew the most likes and comments; posts without any stay out. */
  private List<PublicationFeed.PopularItem> topUp(
      List<PublicationFeed.PopularItem> popular, @Nullable UUID viewerMemberId, int size) {
    if (popular.size() >= size) return popular;
    Set<UUID> listed =
        popular.stream().map(item -> item.publication().id()).collect(Collectors.toSet());
    List<PublicationFeed.Item> newest =
        feed.list(viewerMemberId, viewerMemberId != null, null, NEWEST).items().stream()
            .filter(item -> !listed.contains(item.id()))
            .toList();
    Map<UUID, FeedItemDetails.Counts> counts =
        details.counts(newest.stream().map(PublicationFeed.Item::id).toList());
    Map<UUID, Long> answers = new HashMap<>();
    counts.forEach((id, found) -> answers.put(id, found.likes() + found.comments()));
    return Stream.concat(
            popular.stream(),
            newest.stream()
                .filter(item -> answers.getOrDefault(item.id(), 0L) > 0)
                .sorted(
                    Comparator.comparingLong(
                            (PublicationFeed.Item item) -> answers.getOrDefault(item.id(), 0L))
                        .reversed())
                .map(
                    item -> {
                      FeedItemDetails.Counts found = counts.get(item.id());
                      return new PublicationFeed.PopularItem(
                          item, found == null ? 0 : found.likes());
                    }))
        .limit(size)
        .toList();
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
