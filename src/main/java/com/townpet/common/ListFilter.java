package com.townpet.common;

import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.lang.Nullable;

/** Collects the conditions of a public list's query together with their values. */
public final class ListFilter {
  private final StringBuilder sql;
  private final List<Object> values = new ArrayList<>();

  /**
   * @param base conditions that every reader's list has; column names here are never user input
   */
  public ListFilter(String base) {
    sql = new StringBuilder(" WHERE ").append(base);
  }

  public ListFilter and(String condition, Object... arguments) {
    sql.append(" AND ").append(condition);
    values.addAll(Arrays.asList(arguments));
    return this;
  }

  /** Leaves out the posts of members on either side of a block. */
  public ListFilter without(String authorColumn, Set<UUID> blocked) {
    if (blocked.isEmpty()) return this;
    String ids = blocked.stream().map(UUID::toString).collect(Collectors.joining(",", "{", "}"));
    return and(authorColumn + " <> ALL (CAST(? AS uuid[]))", ids);
  }

  /** Orders newest first and starts after the cursor. */
  public String newestFirst(String timeColumn, @Nullable String cursor, int limit) {
    return page(timeColumn, cursor, limit, "<", " DESC");
  }

  /** Orders the soonest first and starts after the cursor. */
  public String soonestFirst(String timeColumn, @Nullable String cursor, int limit) {
    return page(timeColumn, cursor, limit, ">", "");
  }

  public Object[] values() {
    return values.toArray();
  }

  private String page(
      String timeColumn, @Nullable String cursor, int limit, String comparison, String direction) {
    if (cursor != null && !cursor.isBlank()) {
      PageCursor from = PageCursor.decode(cursor);
      and("(" + timeColumn + ", id) " + comparison + " (?, ?)", Timestamp.from(from.createdAt()), from.id());
    }
    // One row more than asked for says whether another page follows.
    values.add(limit + 1);
    return sql + " ORDER BY " + timeColumn + direction + ", id" + direction + " LIMIT ?";
  }
}
