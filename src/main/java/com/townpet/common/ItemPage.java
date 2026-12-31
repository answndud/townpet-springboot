package com.townpet.common;

import java.util.List;
import java.util.function.Function;
import org.springframework.lang.Nullable;

/** One page of a public list, and where the next one starts. */
public record ItemPage<T>(List<T> items, @Nullable String nextCursor) {
  /**
   * @param rows one more than {@code limit} when another page follows
   */
  public static <T> ItemPage<T> of(List<T> rows, int limit, Function<T, PageCursor> position) {
    if (rows.size() <= limit) return new ItemPage<>(List.copyOf(rows), null);
    List<T> page = List.copyOf(rows.subList(0, limit));
    return new ItemPage<>(page, position.apply(page.getLast()).encode());
  }

  /** Converts the whole page at once, so that names and pictures take one query each. */
  public <R> ItemPage<R> convert(Function<List<T>, List<R>> conversion) {
    return new ItemPage<>(conversion.apply(items), nextCursor);
  }
}
