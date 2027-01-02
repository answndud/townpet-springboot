package com.townpet.publication;

import com.townpet.publication.api.BodyStyle;
import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.springframework.lang.Nullable;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

final class BodyStyles {
  static final int MAX_COUNT = 1000;

  private BodyStyles() {}

  /** The styles of the body as it is saved, without the spaces around it. */
  static List<BodyStyle> fit(String body, List<BodyStyle> styles) {
    String trimmed = body.trim();
    int cut = trimmed.isEmpty() ? 0 : body.indexOf(trimmed);
    List<BodyStyle> fitted = new ArrayList<>();
    int previousEnd = 0;
    for (BodyStyle style : styles) {
      if (style == null
          || style.start() < previousEnd
          || style.end() <= style.start()
          || style.end() > body.length()) {
        throw new PublicationPolicyException("Invalid body styles");
      }
      previousEnd = style.end();
      int start = Math.max(0, style.start() - cut);
      int end = Math.min(trimmed.length(), style.end() - cut);
      if (start < end && !isPlain(style)) fitted.add(moved(style, start, end));
    }
    return List.copyOf(fitted);
  }

  private static boolean isPlain(BodyStyle style) {
    return Stream.of(style.bold(), style.italic(), style.underline(), style.strike())
            .noneMatch(Boolean.TRUE::equals)
        && style.color() == null
        && style.size() == null;
  }

  private static BodyStyle moved(BodyStyle style, int start, int end) {
    return new BodyStyle(
        start,
        end,
        style.bold(),
        style.italic(),
        style.underline(),
        style.strike(),
        style.color(),
        style.size());
  }

  @Converter
  static class ListConverter implements AttributeConverter<List<BodyStyle>, String> {
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final TypeReference<List<BodyStyle>> LIST = new TypeReference<>() {};

    @Override
    @Nullable
    public String convertToDatabaseColumn(@Nullable List<BodyStyle> styles) {
      return styles == null || styles.isEmpty() ? null : JSON.writeValueAsString(styles);
    }

    @Override
    public List<BodyStyle> convertToEntityAttribute(@Nullable String json) {
      return json == null ? List.of() : JSON.readValue(json, LIST);
    }
  }
}
