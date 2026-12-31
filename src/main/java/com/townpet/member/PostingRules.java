package com.townpet.member;

import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** What moderators decide about writing: banned words, and who may write or sign up. */
@Component
public class PostingRules {
  private final JdbcTemplate jdbc;
  private final boolean guestCommentsAvailable;

  PostingRules(
      JdbcTemplate jdbc,
      @Value("${townpet.engagement.guest-comments.enabled:false}") boolean guestCommentsAvailable) {
    this.jdbc = jdbc;
    this.guestCommentsAvailable = guestCommentsAvailable;
  }

  public Switches switches() {
    return jdbc.query(
            "SELECT guest_posts_enabled, guest_comments_enabled, member_writing_enabled, sign_up_enabled"
                + " FROM posting_setting",
            (rs, row) ->
                new Switches(
                    rs.getBoolean("guest_posts_enabled"),
                    guestCommentsAvailable && rs.getBoolean("guest_comments_enabled"),
                    rs.getBoolean("member_writing_enabled"),
                    rs.getBoolean("sign_up_enabled")))
        .getFirst();
  }

  /** One switch at a time, so that a console opened earlier does not undo another one. */
  @Transactional
  void turn(Switch which, boolean on, UUID moderator) {
    int changed =
        jdbc.update(
            "UPDATE posting_setting SET "
                + which.column
                + " = ? WHERE id = 1 AND "
                + which.column
                + " <> ?",
            on,
            on);
    if (changed == 0) return;
    jdbc.update(
        "INSERT INTO moderation_action (id, actor_member_id, target_type, action)"
            + " VALUES (?, ?, 'POSTING_SWITCH', ?)",
        UUID.randomUUID(),
        moderator,
        which.name() + (on ? "_ON" : "_OFF"));
  }

  List<String> words() {
    return jdbc.queryForList("SELECT word FROM banned_word ORDER BY word", String.class);
  }

  void addWord(String normalized) {
    jdbc.update("INSERT INTO banned_word (word) VALUES (?) ON CONFLICT DO NOTHING", normalized);
  }

  void removeWord(String normalized) {
    jdbc.update("DELETE FROM banned_word WHERE word = ?", normalized);
  }

  public boolean hasBannedWord(String text) {
    return Boolean.TRUE.equals(
        jdbc.queryForObject(
            "SELECT EXISTS (SELECT 1 FROM banned_word WHERE position(word IN ?) > 0)",
            Boolean.class,
            normalize(text)));
  }

  /** Spaces and symbols inside a word do not get it past the check. */
  static String normalize(String text) {
    return text.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]", "");
  }

  /** {@code posts} and {@code comments} are the guests' ones. */
  public record Switches(
      boolean posts, boolean comments, boolean memberWriting, boolean signUp) {}

  enum Switch {
    GUEST_POSTS("guest_posts_enabled"),
    GUEST_COMMENTS("guest_comments_enabled"),
    MEMBER_WRITING("member_writing_enabled"),
    SIGN_UP("sign_up_enabled");

    private final String column;

    Switch(String column) {
      this.column = column;
    }
  }
}
