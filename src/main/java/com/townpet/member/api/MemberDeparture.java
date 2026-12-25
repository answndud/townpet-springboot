package com.townpet.member.api;

import java.util.List;
import java.util.UUID;

/**
 * What a module has to do when a member deletes the account. Every bean of this type is asked, all
 * inside the transaction that deletes the account.
 */
public interface MemberDeparture {
  /** Unfinished things other people rely on. The member has to end them before leaving. */
  default List<OpenActivity> openActivities(UUID memberId) {
    return List.of();
  }

  /** Removes private data, and ends what the member has no way of ending. */
  default void onDeparture(UUID memberId) {}

  record OpenActivity(Kind kind, UUID id, String title) {}

  enum Kind {
    MARKETPLACE_LISTING,
    GATHERING,
    CARE_REQUEST,
    LOST_FOUND_ALERT
  }
}
