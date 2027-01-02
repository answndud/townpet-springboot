package com.townpet.publication.api;

import com.fasterxml.jackson.annotation.JsonInclude;
import org.springframework.lang.Nullable;

/**
 * How the characters of a body from {@code start} up to {@code end} look. Only these choices exist,
 * so a post can never carry markup of its own.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record BodyStyle(
    int start,
    int end,
    @Nullable Boolean bold,
    @Nullable Boolean italic,
    @Nullable Boolean underline,
    @Nullable Boolean strike,
    @Nullable Color color,
    @Nullable Size size) {

  public enum Color {
    RED,
    ORANGE,
    GREEN,
    BLUE,
    PURPLE,
    GRAY
  }

  public enum Size {
    SMALL,
    LARGE,
    XLARGE
  }
}
