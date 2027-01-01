package com.townpet.relationship.api;

import java.util.Optional;
import java.util.UUID;

/** Something two members agreed on. The module that owns it says who they are. */
public interface ContactAgreement {
  Kind kind();

  /** Empty once the agreement has ended, was called off, or its post is gone. */
  Optional<Parties> find(UUID id);

  enum Kind {
    CARE,
    VOLUNTEER,
    MARKETPLACE,
    ADOPTION,
    LOST_FOUND
  }

  /**
   * The two members and the post they agreed on.
   *
   * @param ownerId who wrote the post
   * @param path the page of the post
   */
  record Parties(UUID ownerId, UUID partnerId, String title, String path) {}
}
