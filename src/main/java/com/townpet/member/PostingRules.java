package com.townpet.member;

import java.util.List;
import java.util.Locale;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** What moderators decide about writing: banned words and whether guests may write. */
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

  public Guests guests() {
    return jdbc.query(
            "SELECT guest_posts_enabled, guest_comments_enabled FROM posting_setting",
            (rs, row) ->
                new Guests(
                    rs.getBoolean("guest_posts_enabled"),
                    guestCommentsAvailable && rs.getBoolean("guest_comments_enabled")))
        .getFirst();
  }

  void setGuests(boolean posts, boolean comments) {
    jdbc.update(
        "UPDATE posting_setting SET guest_posts_enabled = ?, guest_comments_enabled = ? WHERE id = 1",
        posts,
        comments);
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

  public record Guests(boolean posts, boolean comments) {}
}
