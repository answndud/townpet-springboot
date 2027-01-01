package com.townpet.publication;

import com.townpet.common.CurrentMember;
import com.townpet.publication.api.PublicationFeed;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/posts/suggestions")
class LegacySuggestionController {
  private final PublicationFeed feed;

  LegacySuggestionController(PublicationFeed feed) {
    this.feed = feed;
  }

  @GetMapping
  List<PublicationController.PublicationResponse> list(
      @CurrentMember(required = false) @Nullable UUID viewer) {
    return feed.list(viewer, viewer != null, null, 10).items().stream()
        .map(
            item ->
                new PublicationController.PublicationResponse(
                    item.id(),
                    PublicationType.valueOf(item.type()),
                    item.authorId(),
                    item.title(),
                    item.body(),
                    PublicationLifecycle.valueOf(item.lifecycle()),
                    item.createdAt(),
                    item.updatedAt(),
                    item.version()))
        .toList();
  }
}
