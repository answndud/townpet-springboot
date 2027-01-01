package com.townpet.common;

/** Search text for LIKE, where a visitor's "%" and "_" are ordinary letters. */
public final class LikePattern {
  private LikePattern() {}

  public static String containing(String text) {
    return "%" + text.replaceAll("([\\\\%_])", "\\\\$1") + "%";
  }
}
