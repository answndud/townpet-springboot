package com.townpet.support;

import java.util.List;
import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.JdbcTemplate;

/** Reads the notifications of one page once every event about it has been handled. */
public final class SentNotifications {
  private SentNotifications() {}

  /** Each entry is the email of the recipient and the type. */
  public static List<String> of(JdbcTemplate jdbc, String targetPath) throws InterruptedException {
    for (int attempt = 0; attempt < 400 && unhandled(jdbc, targetPath) > 0; attempt++) {
      Thread.sleep(50);
    }
    return jdbc.queryForList(
        "SELECT c.email || ' ' || n.type FROM notification n JOIN identity_credential c"
            + " ON c.member_id = n.recipient_member_id WHERE n.target_path = ? ORDER BY 1",
        String.class,
        targetPath);
  }

  /** What one member was told about a page, or without a page for null, oldest first. */
  public static List<String> titles(
      JdbcTemplate jdbc, String recipientEmail, @Nullable String targetPath)
      throws InterruptedException {
    for (int attempt = 0; attempt < 400 && unhandled(jdbc, targetPath) > 0; attempt++) {
      Thread.sleep(50);
    }
    return jdbc.queryForList(
        "SELECT n.title FROM notification n JOIN identity_credential c"
            + " ON c.member_id = n.recipient_member_id"
            + " WHERE c.email = ? AND n.target_path IS NOT DISTINCT FROM CAST(? AS text)"
            + " ORDER BY n.created_at, n.id",
        String.class,
        recipientEmail,
        targetPath);
  }

  private static int unhandled(JdbcTemplate jdbc, @Nullable String targetPath) {
    return jdbc.queryForObject(
        "SELECT count(*) FROM event_publication WHERE completion_date IS NULL"
            + " AND serialized_event LIKE ?",
        Integer.class,
        targetPath == null ? "%" : "%\"" + targetPath + "\"%");
  }
}
