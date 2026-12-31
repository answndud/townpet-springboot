package com.townpet.common;

import java.time.Duration;
import java.time.Instant;
import org.springframework.http.HttpStatus;

/**
 * How long the writer of a post or a comment may change it. Later, the likes and answers it has
 * collected could be put under another text. Deleting is never limited, so that personal details
 * can always be taken back.
 */
public final class EditWindow {
  private static final Duration LENGTH = Duration.ofDays(7);

  private EditWindow() {}

  public static void requireOpen(Instant createdAt, Instant now) {
    if (!now.isBefore(createdAt.plus(LENGTH))) throw new EditWindowClosedException();
  }

  static final class EditWindowClosedException extends DomainProblemException {
    EditWindowClosedException() {
      super(HttpStatus.FORBIDDEN, "EDIT_WINDOW_CLOSED");
    }
  }
}
