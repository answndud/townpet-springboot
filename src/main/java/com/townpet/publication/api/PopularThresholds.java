package com.townpet.publication.api;

import com.townpet.catalog.api.AnimalInterestCatalog;
import com.townpet.common.DomainProblemException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** How many likes a post needs for the popular list of each board. Moderators set it. */
@Component
public class PopularThresholds {
  /** The front page and the board of all animals. */
  public static final String ALL = "ALL";

  private static final int DEFAULT = 20;
  private static final int MAX = 1000;

  private final JdbcTemplate jdbc;

  PopularThresholds(JdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  public long of(String board) {
    return jdbc
        .queryForList(
            "SELECT min_likes FROM popular_threshold WHERE board_code = ?", Integer.class, board)
        .stream()
        .findFirst()
        .orElse(DEFAULT);
  }

  @Transactional(readOnly = true)
  public List<Threshold> list() {
    Map<String, Integer> set =
        jdbc
            .query(
                "SELECT board_code, min_likes FROM popular_threshold",
                (rs, row) -> Map.entry(rs.getString("board_code"), rs.getInt("min_likes")))
            .stream()
            .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
    List<Threshold> thresholds = new ArrayList<>();
    thresholds.add(new Threshold(ALL, set.getOrDefault(ALL, DEFAULT)));
    AnimalInterestCatalog.options()
        .forEach(
            animal ->
                thresholds.add(
                    new Threshold(animal.code(), set.getOrDefault(animal.code(), DEFAULT))));
    return thresholds;
  }

  /** Takes only the boards that change, so that a console opened earlier does not undo another one. */
  @Transactional
  public void change(Map<String, Integer> changes, UUID moderator) {
    changes.forEach(
        (board, minLikes) -> {
          if (minLikes == null || minLikes < 1 || minLikes > MAX) throw new InvalidThresholdException();
          String name = boardName(board);
          long before = of(board);
          if (before == minLikes) return;
          jdbc.update(
              "INSERT INTO popular_threshold (board_code, min_likes) VALUES (?, ?)"
                  + " ON CONFLICT (board_code) DO UPDATE SET min_likes = EXCLUDED.min_likes",
              board,
              minLikes);
          jdbc.update(
              "INSERT INTO moderation_action (id, actor_member_id, target_type, action, reason)"
                  + " VALUES (?, ?, 'POPULAR_THRESHOLD', 'CHANGE', ?)",
              UUID.randomUUID(),
              moderator,
              name + " 추천 " + before + "개 → " + minLikes + "개");
        });
  }

  private static String boardName(String board) {
    if (ALL.equals(board)) return "전체";
    return AnimalInterestCatalog.options().stream()
        .filter(animal -> animal.code().equals(board))
        .map(AnimalInterestCatalog.Option::label)
        .findFirst()
        .orElseThrow(InvalidThresholdException::new);
  }

  public record Threshold(String board, int minLikes) {}

  static final class InvalidThresholdException extends DomainProblemException {
    InvalidThresholdException() {
      super(HttpStatus.BAD_REQUEST, "POPULAR_THRESHOLD_INVALID");
    }
  }
}
