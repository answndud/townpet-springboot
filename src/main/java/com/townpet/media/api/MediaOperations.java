package com.townpet.media.api;

import java.time.Instant;
import java.util.Collection;
import java.util.UUID;

/** Operational media lifecycle actions exposed to the operations module. */
public interface MediaOperations {
  /** Files whose time to upload ended before this and that no post has. */
  CleanupReport inspectExpiredUploads(Instant now);

  CleanupReport cleanupExpiredUploads(Instant now);

  /** Deletes the files of these posts, of whatever kind, for good. */
  int deleteAttached(Collection<UUID> postIds);

  record CleanupReport(
      int candidateCount, long candidateBytes, int deletedCount, Instant observedAt) {}
}
