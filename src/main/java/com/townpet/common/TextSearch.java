package com.townpet.common;

import java.util.Locale;
import org.springframework.lang.Nullable;

/** Words to find in the title, the body or both, as the search box of a board sends them. */
public record TextSearch(String text, boolean inTitle, boolean inBody) {
  /** Null when there is nothing to look for. Any field but TITLE and BODY means both. */
  @Nullable
  public static TextSearch of(@Nullable String query, @Nullable String field) {
    if (query == null || query.isBlank()) return null;
    return new TextSearch(
        query.trim().toLowerCase(Locale.ROOT), !"BODY".equals(field), !"TITLE".equals(field));
  }

  public boolean matches(String title, String body) {
    return (inTitle && title.toLowerCase(Locale.ROOT).contains(text))
        || (inBody && body.toLowerCase(Locale.ROOT).contains(text));
  }
}
