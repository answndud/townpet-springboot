package com.townpet.support;

import java.time.Duration;
import java.util.List;
import org.awaitility.Awaitility;
import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.JdbcTemplate;

/** Notifications are saved in the background after the request that caused them has ended. */
public final class Notifications {
  private Notifications() {}

  /** Waits until this member has exactly these notifications about the page, oldest first. */
  public static void await(
      JdbcTemplate jdbc, String recipientEmail, @Nullable String targetPath, String... titles) {
    Awaitility.await()
        .atMost(Duration.ofSeconds(5))
        .until(
            () ->
                jdbc.queryForList(
                    "SELECT n.title FROM notification n"
                        + " JOIN member_account m ON m.id = n.recipient_member_id"
                        + " WHERE m.email = ? AND n.target_path IS NOT DISTINCT FROM CAST(? AS text) ORDER BY n.created_at, n.id",
                    String.class,
                    recipientEmail,
                    targetPath),
            List.of(titles)::equals);
  }
}
