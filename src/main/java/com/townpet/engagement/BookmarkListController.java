package com.townpet.engagement;

import com.townpet.common.CurrentMember;
import com.townpet.common.ItemPage;
import com.townpet.common.MemberOnly;
import com.townpet.publication.api.PublicationView;
import com.townpet.common.TextSearch;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import org.springframework.lang.Nullable;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/members/me/bookmarks")
class BookmarkListController {
  private final BookmarkService bookmarks;

  BookmarkListController(BookmarkService bookmarks) {
    this.bookmarks = bookmarks;
  }

  @GetMapping
  @MemberOnly
  List<UUID> list(@CurrentMember UUID memberId) {
    return bookmarks.list(memberId);
  }

  @GetMapping("/publications")
  @MemberOnly
  ItemPage<PublicationView> listPublications(
      @CurrentMember UUID memberId,
      @RequestParam(required = false) @Nullable String cursor,
      @RequestParam(required = false) @Size(max = 100) @Nullable String query,
      @RequestParam(required = false) @Nullable String searchField) {
    return bookmarks.listPublications(memberId, TextSearch.of(query, searchField), cursor);
  }
}
