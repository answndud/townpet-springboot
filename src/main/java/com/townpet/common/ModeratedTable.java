package com.townpet.common;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.lang.Nullable;

/** Moderates the posts of one table through its {@code hidden_at} column. */
public abstract class ModeratedTable implements ModeratedContent {
  private final JdbcTemplate jdbc;
  private final String kind;
  private final String table;
  private final String author;
  private final String select;

  /** The names go into SQL as they are, so they must be constants. */
  protected ModeratedTable(
      JdbcTemplate jdbc, String kind, String table, String author, String title, String body) {
    this.jdbc = jdbc;
    this.kind = kind;
    this.table = table;
    this.author = author;
    this.select =
        "SELECT id, %s AS title, LEFT(%s, 200) AS excerpt, %s AS author_id, hidden_at FROM %s"
            .formatted(title, body, author, table);
  }

  @Override
  public String kind() {
    return kind;
  }

  @Override
  public Optional<Item> find(UUID id) {
    return jdbc.query(select + " WHERE id = ? AND " + existsCondition(), (row, index) -> item(row), id).stream()
        .findFirst();
  }

  /** Leaves out rows that their author removed for good, as a constant SQL condition. */
  protected String existsCondition() {
    return "TRUE";
  }

  /** Tells what a moderator hid from what its author deleted, as a constant SQL condition. */
  protected String hiddenByModeratorCondition() {
    return "TRUE";
  }

  /** Narrows which posts others than the author may open, as a constant SQL condition. */
  protected String publicCondition() {
    return "TRUE";
  }

  @Override
  public Optional<Item> findReadable(UUID id, @Nullable UUID viewer) {
    return jdbc
        .query(
            select
                + " WHERE id = ? AND hidden_at IS NULL AND "
                + existsCondition()
                + " AND ("
                + publicCondition()
                + " OR "
                + author
                + " = CAST(? AS uuid))",
            (row, index) -> item(row),
            id,
            viewer)
        .stream()
        .findFirst();
  }

  @Override
  public Set<UUID> publicIds(Collection<UUID> ids) {
    if (ids.isEmpty()) return Set.of();
    return Set.copyOf(
        jdbc.queryForList(
            "SELECT id FROM "
                + table
                + " WHERE hidden_at IS NULL AND "
                + existsCondition()
                + " AND ("
                + publicCondition()
                + ") AND id IN ("
                + String.join(", ", Collections.nCopies(ids.size(), "?"))
                + ")",
            UUID.class,
            ids.toArray()));
  }

  @Override
  public List<Item> hidden(int limit) {
    return jdbc.query(
        select
            + " WHERE hidden_at IS NOT NULL AND "
            + hiddenByModeratorCondition()
            + " AND "
            + existsCondition()
            + " ORDER BY hidden_at DESC, id DESC LIMIT ?",
        (row, index) -> item(row),
        limit);
  }

  @Override
  public boolean setHidden(UUID id, @Nullable Instant hiddenAt) {
    return hiddenAt == null
        ? jdbc.update(
                "UPDATE "
                    + table
                    + " SET hidden_at = NULL WHERE id = ? AND hidden_at IS NOT NULL AND "
                    + hiddenByModeratorCondition(),
                id)
            == 1
        : jdbc.update(
                "UPDATE " + table + " SET hidden_at = ? WHERE id = ? AND hidden_at IS NULL AND " + existsCondition(),
                Timestamp.from(hiddenAt),
                id)
            == 1;
  }

  @Override
  public List<UUID> hideAllBy(UUID member, Instant hiddenAt) {
    return jdbc.queryForList(
        "UPDATE "
            + table
            + " SET hidden_at = ? WHERE "
            + author
            + " = ? AND hidden_at IS NULL AND "
            + existsCondition()
            + " RETURNING id",
        UUID.class,
        Timestamp.from(hiddenAt),
        member);
  }

  @Override
  public int showAllBy(UUID member, Collection<Instant> hiddenAt) {
    int shown = 0;
    for (Instant time : hiddenAt) {
      shown +=
          jdbc.update(
              "UPDATE "
                  + table
                  + " SET hidden_at = NULL WHERE "
                  + author
                  + " = ? AND hidden_at = ? AND "
                  + hiddenByModeratorCondition(),
              member,
              Timestamp.from(time));
    }
    return shown;
  }

  private Item item(ResultSet row) throws SQLException {
    Timestamp hiddenAt = row.getTimestamp("hidden_at");
    return new Item(
        kind,
        row.getObject("id", UUID.class),
        row.getString("title"),
        row.getString("excerpt"),
        row.getObject("author_id", UUID.class),
        hiddenAt == null ? null : hiddenAt.toInstant());
  }
}
