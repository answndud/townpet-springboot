package com.townpet.common;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;

/** One kind of post that its author may delete. */
public interface DeletableContent {
  /** The {@code item_kind} of these posts in the public feed. */
  String kind();

  /** The type of a notification about these posts. */
  String notificationType();

  /** Takes the post away from everyone but the operators, for good. Needs a transaction. */
  Deleted delete(UUID member, UUID id, Instant now);

  /** {@code involved} are the members whose plan depended on the post. */
  record Deleted(String title, Set<UUID> involved) {}

  final class NotFoundException extends DomainProblemException {
    public NotFoundException() {
      super(HttpStatus.NOT_FOUND, "CONTENT_NOT_FOUND");
    }
  }

  final class NotAuthorException extends DomainProblemException {
    NotAuthorException() {
      super(HttpStatus.FORBIDDEN, "CONTENT_OWNERSHIP");
    }
  }

  /** Someone has already agreed to it, so the author has to call that off first. */
  final class InProgressException extends DomainProblemException {
    InProgressException() {
      super(HttpStatus.CONFLICT, "CONTENT_IN_PROGRESS");
    }
  }
}
