package com.townpet.marketplace;

import com.townpet.common.DomainProblemException;
import com.townpet.common.ItemPage;
import com.townpet.common.ListFilter;
import com.townpet.common.PageCursor;
import com.townpet.common.UuidV7;
import com.townpet.engagement.api.CommentAuthors;
import com.townpet.member.api.MemberDirectory;
import com.townpet.notification.api.NotificationEvent;
import com.townpet.relationship.api.BlockDirectory;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.lang.Nullable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class MarketplaceListingService {
  private final JdbcTemplate jdbc;

  private final CommentAuthors commenters;
  private final MemberDirectory members;
  private final BlockDirectory blocks;
  private final ApplicationEventPublisher events;

  MarketplaceListingService(
      JdbcTemplate jdbc,
      CommentAuthors commenters,
      MemberDirectory members,
      BlockDirectory blocks,
      ApplicationEventPublisher events) {
    this.commenters = commenters;
    this.members = members;
    this.blocks = blocks;
    this.events = events;
    this.jdbc = jdbc;
  }

  @Transactional
  ListingView create(
      UUID ownerMemberId,
      MarketplaceListingKind kind,
      String title,
      String description,
      Long priceKrw,
      @Nullable UUID neighborhoodId) {
    if (kind == MarketplaceListingKind.GROUP_BUY) throw new GroupBuyClosedException();
    UUID id = UuidV7.randomUuid();
    jdbc.update(
        "INSERT INTO market_listing "
            + "(id, owner_member_id, kind, title, description, price_krw, neighborhood_id) "
            + "VALUES (?, ?, ?, ?, ?, ?, ?)",
        id,
        ownerMemberId,
        kind.name(),
        title.trim(),
        description.trim(),
        priceKrw,
        neighborhoodId);
    return findAny(id);
  }

  @Transactional(readOnly = true)
  Optional<ListingView> find(UUID id, @Nullable UUID viewerMemberId) {
    return jdbc
        .query(
            "SELECT id, owner_member_id, kind, status, title, description, price_krw, "
                + "created_at, updated_at, version, neighborhood_id, buyer_member_id FROM market_listing "
                + "WHERE hidden_at IS NULL AND id = ? AND (status IN ('AVAILABLE', 'RESERVED')"
                + " OR owner_member_id = ? OR buyer_member_id = ?)",
            (rs, rowNum) -> map(rs),
            id,
            viewerMemberId,
            viewerMemberId)
        .stream()
        .findFirst();
  }

  @Transactional(readOnly = true)
  ListingView findAny(UUID id) {
    return jdbc
        .query(
            "SELECT id, owner_member_id, kind, status, title, description, price_krw, "
                + "created_at, updated_at, version, neighborhood_id, buyer_member_id FROM market_listing WHERE id = ? AND hidden_at IS NULL",
            (rs, rowNum) -> map(rs),
            id)
        .stream()
        .findFirst()
        .orElseThrow(MarketplaceListingNotFoundException::new);
  }

  @Transactional(readOnly = true)
  ItemPage<ListingView> listAvailable(
      Optional<MarketplaceListingKind> kind,
      @Nullable UUID neighborhoodId,
      String query,
      String searchField,
      Set<UUID> blocked,
      @Nullable String cursor,
      int limit) {
    PageCursor.requireLimit(limit, 50);
    ListFilter filter =
        new ListFilter("hidden_at IS NULL AND status = 'AVAILABLE'")
            .without("owner_member_id", blocked);
    kind.ifPresent(value -> filter.and("kind = ?", value.name()));
    if (neighborhoodId != null) filter.and("neighborhood_id = ?", neighborhoodId);
    if (!query.isBlank()) {
      String searched =
          switch (searchField) {
            case "TITLE" -> "title";
            case "BODY" -> "description";
            default -> "title || ' ' || description";
          };
      filter.and("position(lower(?) in lower(" + searched + ")) > 0", query);
    }
    String sql =
        "SELECT id, owner_member_id, kind, status, title, description, price_krw, "
            + "created_at, updated_at, version, neighborhood_id, buyer_member_id FROM market_listing"
            + filter.newestFirst("created_at", cursor, limit);
    return ItemPage.of(
        jdbc.query(sql, (rs, rowNum) -> map(rs), filter.values()),
        limit,
        item -> new PageCursor(item.createdAt(), item.id()));
  }

  /** Members who commented on the listing. Only they can be chosen, so that nobody is unasked. */
  @Transactional(readOnly = true)
  List<UUID> possibleBuyers(UUID ownerMemberId, UUID listingId) {
    if (!findAny(listingId).ownerMemberId().equals(ownerMemberId)) {
      throw new MarketplaceListingOwnershipException();
    }
    return commenters.membersOn("MARKETPLACE", listingId).stream()
        .filter(member -> !member.equals(ownerMemberId))
        .filter(members::exists)
        .filter(member -> !blocks.isBlocked(ownerMemberId, member))
        .toList();
  }

  /**
   * {@code buyerMemberId} counts only for a reservation. A finished or cancelled listing keeps its
   * buyer, who can still read it; putting it back on sale forgets them.
   */
  @Transactional
  ListingView changeStatus(
      UUID ownerMemberId,
      UUID listingId,
      MarketplaceListingStatus nextStatus,
      @Nullable UUID buyerMemberId,
      long version) {
    ListingView current = findAny(listingId);
    if (!current.ownerMemberId().equals(ownerMemberId)) {
      throw new MarketplaceListingOwnershipException();
    }
    if (current.version() != version || !isAllowed(current.status(), nextStatus)) {
      throw new MarketplaceListingStateException();
    }
    UUID buyer =
        switch (nextStatus) {
          case RESERVED -> buyerMemberId;
          case AVAILABLE -> null;
          case COMPLETED, CANCELLED -> current.buyerMemberId();
        };
    if (nextStatus == MarketplaceListingStatus.RESERVED
        && buyer != null
        && !possibleBuyers(ownerMemberId, listingId).contains(buyer)) {
      throw new MarketplaceBuyerException();
    }
    int updated =
        jdbc.update(
            "UPDATE market_listing SET status = ?, buyer_member_id = ?, updated_at = CURRENT_TIMESTAMP, version = version + 1 "
                + "WHERE id = ? AND owner_member_id = ? AND version = ?",
            nextStatus.name(),
            buyer,
            listingId,
            ownerMemberId,
            version);
    if (updated != 1) throw new MarketplaceListingStateException();
    recordChange(current, ownerMemberId, nextStatus);
    String post = "\"" + current.title() + "\" 글";
    UUID told = nextStatus == MarketplaceListingStatus.RESERVED ? buyer : current.buyerMemberId();
    if (told != null) {
      switch (nextStatus) {
        case RESERVED ->
            tell(told, ownerMemberId, listingId, "거래 상대로 정해졌습니다", post + "에서 연락 메모를 함께 쓸 수 있습니다.");
        case AVAILABLE ->
            tell(told, ownerMemberId, listingId, "거래 예약이 취소되었습니다", post + "이 다시 거래 가능으로 바뀌었습니다.");
        case COMPLETED ->
            tell(told, ownerMemberId, listingId, "거래가 완료되었습니다", post + "을 글쓴이가 거래 완료로 바꿨습니다.");
        case CANCELLED ->
            tell(told, ownerMemberId, listingId, "거래 글이 취소되었습니다", "글쓴이가 " + post + "을 취소했습니다.");
      }
    }
    return findAny(listingId);
  }

  /** The buyer steps back, and the listing is on sale again. */
  @Transactional
  void withdraw(UUID buyerMemberId, UUID listingId) {
    ListingView current = findAny(listingId);
    int updated =
        jdbc.update(
            "UPDATE market_listing SET status = 'AVAILABLE', buyer_member_id = NULL,"
                + " updated_at = CURRENT_TIMESTAMP, version = version + 1"
                + " WHERE id = ? AND status = 'RESERVED' AND buyer_member_id = ?",
            listingId,
            buyerMemberId);
    if (updated != 1) throw new MarketplaceListingStateException();
    recordChange(current, buyerMemberId, MarketplaceListingStatus.AVAILABLE);
    tell(
        current.ownerMemberId(),
        buyerMemberId,
        listingId,
        "거래 상대가 예약을 그만두었습니다",
        "\"" + current.title() + "\" 글이 다시 거래 가능으로 바뀌었습니다.");
  }

  private void recordChange(ListingView current, UUID actor, MarketplaceListingStatus next) {
    jdbc.update(
        "INSERT INTO market_listing_status_history "
            + "(id, listing_id, actor_member_id, from_status, to_status) VALUES (?, ?, ?, ?, ?)",
        UuidV7.randomUuid(),
        current.id(),
        actor,
        current.status().name(),
        next.name());
  }

  private void tell(UUID member, UUID actor, UUID listingId, String title, String body) {
    events.publishEvent(
        new NotificationEvent(
            member,
            UuidV7.randomUuid(),
            actor,
            "MARKETPLACE",
            title,
            body,
            "/marketplace/" + listingId));
  }

  @Transactional
  ListingView update(
      UUID ownerMemberId,
      UUID listingId,
      String title,
      String description,
      Long priceKrw,
      @Nullable UUID neighborhoodId,
      long version) {
    ListingView current = findAny(listingId);
    if (!current.ownerMemberId().equals(ownerMemberId)) {
      throw new MarketplaceListingOwnershipException();
    }
    if (current.status() != MarketplaceListingStatus.AVAILABLE) {
      throw new MarketplaceListingStateException();
    }
    int updated =
        jdbc.update(
            "UPDATE market_listing SET title = ?, description = ?, price_krw = ?, neighborhood_id = ?, "
                + "updated_at = CURRENT_TIMESTAMP, version = version + 1 "
                + "WHERE id = ? AND owner_member_id = ? AND status = 'AVAILABLE' AND version = ?",
            title.trim(),
            description.trim(),
            priceKrw,
            neighborhoodId,
            listingId,
            ownerMemberId,
            version);
    if (updated != 1) throw new MarketplaceListingStateException();
    return findAny(listingId);
  }

  private static boolean isAllowed(
      MarketplaceListingStatus current, MarketplaceListingStatus next) {
    return (current == MarketplaceListingStatus.AVAILABLE
            && (next == MarketplaceListingStatus.RESERVED
                || next == MarketplaceListingStatus.COMPLETED
                || next == MarketplaceListingStatus.CANCELLED))
        || (current == MarketplaceListingStatus.RESERVED
            && (next == MarketplaceListingStatus.AVAILABLE
                || next == MarketplaceListingStatus.COMPLETED
                || next == MarketplaceListingStatus.CANCELLED))
        // A seller who pressed the wrong button, or whose trade fell through after all.
        || ((current == MarketplaceListingStatus.COMPLETED
                || current == MarketplaceListingStatus.CANCELLED)
            && next == MarketplaceListingStatus.AVAILABLE);
  }

  private static ListingView map(ResultSet rs) throws SQLException {
    return new ListingView(
        rs.getObject("id", UUID.class),
        rs.getObject("owner_member_id", UUID.class),
        MarketplaceListingKind.valueOf(rs.getString("kind")),
        MarketplaceListingStatus.valueOf(rs.getString("status")),
        rs.getString("title"),
        rs.getString("description"),
        rs.getObject("price_krw", Long.class),
        rs.getTimestamp("created_at").toInstant(),
        rs.getTimestamp("updated_at").toInstant(),
        rs.getLong("version"),
        rs.getObject("neighborhood_id", UUID.class),
        rs.getObject("buyer_member_id", UUID.class));
  }

  record ListingView(
      UUID id,
      UUID ownerMemberId,
      MarketplaceListingKind kind,
      MarketplaceListingStatus status,
      String title,
      String description,
      Long priceKrw,
      Instant createdAt,
      Instant updatedAt,
      long version,
      @Nullable UUID neighborhoodId,
      @Nullable UUID buyerMemberId) {}
}

final class MarketplaceListingNotFoundException extends DomainProblemException {
  MarketplaceListingNotFoundException() {
    super(HttpStatus.NOT_FOUND, "MARKETPLACE_LISTING_NOT_FOUND");
  }
}

final class MarketplaceBuyerException extends DomainProblemException {
  MarketplaceBuyerException() {
    super(HttpStatus.BAD_REQUEST, "MARKETPLACE_BUYER");
  }
}

final class MarketplaceListingOwnershipException extends DomainProblemException {
  MarketplaceListingOwnershipException() {
    super(HttpStatus.FORBIDDEN, "MARKETPLACE_LISTING_OWNERSHIP");
  }
}

final class MarketplaceListingStateException extends DomainProblemException {
  MarketplaceListingStateException() {
    super(HttpStatus.CONFLICT, "MARKETPLACE_LISTING_STATE");
  }
}

/** One listing has one buyer, so a group buy cannot be agreed on. Old ones stay readable. */
final class GroupBuyClosedException extends DomainProblemException {
  GroupBuyClosedException() {
    super(HttpStatus.BAD_REQUEST, "GROUP_BUY_CLOSED");
  }
}
