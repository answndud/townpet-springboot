package com.townpet.common;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.lang.Nullable;

/** One kind of member post that a moderator can take down and bring back. */
public interface ModeratedContent {
  /** The {@code item_kind} of these posts in the public feed. */
  String kind();

  /** Finds a post whether it is hidden or not. */
  Optional<Item> find(UUID id);

  /** Finds a post that this member, or a visitor for null, may open. */
  Optional<Item> findReadable(UUID id, @Nullable UUID viewer);

  /** Which of these posts anyone may open, using at most one query. */
  Set<UUID> publicIds(Collection<UUID> ids);

  /** The posts hidden last come first. */
  List<Item> hidden(int limit);

  /** Hides the post at that time, or shows it again for null. False when nothing changed. */
  boolean setHidden(UUID id, @Nullable Instant hiddenAt);

  /** Hides everything this member shows now, and says which posts those were. */
  List<UUID> hideAllBy(UUID author, Instant hiddenAt);

  /** Members with a plan that still depends on this post, without its author. */
  default Set<UUID> involvedMembers(UUID id) {
    return Set.of();
  }

  /** Where to read it, for a kind without a page of its own. */
  @Nullable
  default String path(UUID id) {
    return null;
  }

  /** Shows what was hidden at exactly these times, so posts hidden one by one stay hidden. */
  int showAllBy(UUID author, Collection<Instant> hiddenAt);

  record Item(
      String kind,
      UUID id,
      String title,
      String excerpt,
      UUID authorMemberId,
      @Nullable Instant hiddenAt) {}
}
