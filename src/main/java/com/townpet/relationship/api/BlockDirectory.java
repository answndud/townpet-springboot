package com.townpet.relationship.api;

import java.util.Set;
import java.util.UUID;

/**
 * Blocks work in both directions: whichever member made the block, neither sees the other. Callers
 * must answer as if the content did not exist, so that nobody learns that they were blocked.
 */
public interface BlockDirectory {
  /** Whether either member has blocked the other. */
  boolean isBlocked(UUID memberId, UUID otherMemberId);

  /** The members whom this member has blocked or who have blocked this member. */
  Set<UUID> blockedMemberIds(UUID memberId);
}
