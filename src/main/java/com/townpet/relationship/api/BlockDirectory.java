package com.townpet.relationship.api;

import java.util.Set;
import java.util.UUID;

public interface BlockDirectory {
  boolean isBlocked(UUID viewerMemberId, UUID authorMemberId);

  /** Whether either member has blocked the other, which hides their profiles from each other. */
  default boolean isBlockedEitherWay(UUID memberId, UUID otherMemberId) {
    return isBlocked(memberId, otherMemberId) || isBlocked(otherMemberId, memberId);
  }

  Set<UUID> blockedAuthorIds(UUID viewerMemberId);
}
