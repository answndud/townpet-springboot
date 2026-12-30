package com.townpet.common;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.lang.Nullable;

/** One kind of member post that a moderator can take down and bring back. */
public interface ModeratedContent {
  /** The {@code item_kind} of these posts in the public feed. */
  String kind();

  /** Finds a post whether it is hidden or not. */
  Optional<Item> find(UUID id);

  /** The posts hidden last come first. */
  List<Item> hidden(int limit);

  /** Hides the post at that time, or shows it again for null. False when nothing changed. */
  boolean setHidden(UUID id, @Nullable Instant hiddenAt);

  /** Hides everything this member shows now. */
  int hideAllBy(UUID author, Instant hiddenAt);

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
