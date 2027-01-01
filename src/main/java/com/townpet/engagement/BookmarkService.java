package com.townpet.engagement;

import com.townpet.common.DomainProblemException;
import com.townpet.common.ItemPage;
import com.townpet.common.PageCursor;
import com.townpet.common.TextSearch;
import com.townpet.publication.api.PublicationAccess;
import com.townpet.publication.api.PublicationView;
import com.townpet.relationship.api.BlockDirectory;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Limit;
import org.springframework.http.HttpStatus;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class BookmarkService {
  private static final int BATCH_SIZE = 100;
  private static final int ENOUGH_MATCHES = 20;

  /** Ends a search through thousands of bookmarks; the next page goes on from there. */
  private static final int MAX_BATCHES = 20;

  private final BookmarkRepository bookmarks;
  private final PublicationAccess publications;
  private final BlockDirectory blocks;
  private final Clock clock;

  BookmarkService(
      BookmarkRepository bookmarks, PublicationAccess publications, BlockDirectory blocks,
      Clock clock) {
    this.bookmarks = bookmarks;
    this.publications = publications;
    this.blocks = blocks;
    this.clock = clock;
  }

  @Transactional(readOnly = true)
  BookmarkState state(UUID publicationId, @Nullable UUID memberId) {
    requireAccessiblePublication(publicationId, memberId);
    boolean active =
        memberId != null
            && bookmarks.findByPublicationIdAndMemberId(publicationId, memberId).isPresent();
    return new BookmarkState(active);
  }

  @Transactional
  BookmarkState set(UUID memberId, UUID publicationId, boolean active) {
    requireAccessiblePublication(publicationId, memberId);
    var existing = bookmarks.findByPublicationIdAndMemberId(publicationId, memberId);
    if (active && existing.isEmpty()) {
      try {
        bookmarks.saveAndFlush(new BookmarkEntity(publicationId, memberId, Instant.now(clock)));
      } catch (DataIntegrityViolationException exception) {
        throw new BookmarkPublicationNotFoundException();
      }
    } else if (!active) {
      existing.ifPresent(bookmarks::delete);
    }
    return new BookmarkState(active);
  }

  @Transactional(readOnly = true)
  List<UUID> list(UUID memberId) {
    return bookmarks.findTop100ByMemberIdOrderByCreatedAtDescIdDesc(memberId).stream()
        .map(BookmarkEntity::getPublicationId)
        .toList();
  }

  /**
   * The saved posts that can still be read, one batch of bookmarks at a time. A batch without any
   * match is followed by the next one, so an empty page means that there is nothing further.
   */
  @Transactional(readOnly = true)
  ItemPage<PublicationView> listPublications(
      UUID memberId, @Nullable TextSearch search, @Nullable String cursor) {
    List<PublicationView> found = new ArrayList<>();
    String next = cursor;
    for (int batch = 0; batch < MAX_BATCHES; batch++) {
      PageCursor from = PageCursor.newestUnless(next);
      ItemPage<BookmarkEntity> page =
          ItemPage.of(
              bookmarks.findPageBefore(
                  memberId, from.createdAt(), from.id(), Limit.of(BATCH_SIZE + 1)),
              BATCH_SIZE,
              bookmark -> new PageCursor(bookmark.getCreatedAt(), bookmark.getId()));
      publications
          .findVisible(
              page.items().stream().map(BookmarkEntity::getPublicationId).toList(), memberId)
          .stream()
          .filter(post -> search == null || search.matches(post.title(), post.body()))
          .forEach(found::add);
      next = page.nextCursor();
      if (next == null || found.size() >= (search == null ? 1 : ENOUGH_MATCHES)) break;
    }
    return new ItemPage<>(found, next);
  }

  private void requireAccessiblePublication(UUID publicationId, @Nullable UUID viewerMemberId) {
    UUID authorId =
        publications.findActive(publicationId).orElseThrow(BookmarkPublicationNotFoundException::new).authorMemberId();
    if (viewerMemberId != null
        && authorId != null
        && blocks.isBlocked(viewerMemberId, authorId)) {
      throw new BookmarkPublicationNotFoundException();
    }
  }

  record BookmarkState(boolean active) {}
}

final class BookmarkPublicationNotFoundException extends DomainProblemException {
  BookmarkPublicationNotFoundException() {
    super(HttpStatus.NOT_FOUND, "BOOKMARK_PUBLICATION_NOT_FOUND");
  }
}
