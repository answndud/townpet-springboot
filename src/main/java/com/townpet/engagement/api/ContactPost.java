package com.townpet.engagement.api;

import com.townpet.relationship.api.ContactAgreement;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.lang.Nullable;

/**
 * Posts whose author picks one member to share a contact note with, through their {@code
 * contact_member_id} column. The id of the agreement is that of the post.
 */
public abstract class ContactPost implements ContactAgreement {
  private final JdbcTemplate jdbc;
  private final Kind kind;
  private final String table;
  private final String author;
  private final String open;
  private final String path;

  /** The names and the condition go into SQL as they are, so they must be constants. */
  protected ContactPost(
      JdbcTemplate jdbc, Kind kind, String table, String author, String open, String path) {
    this.jdbc = jdbc;
    this.kind = kind;
    this.table = table;
    this.author = author;
    this.open = open + " AND hidden_at IS NULL";
    this.path = path;
  }

  @Override
  public final Kind kind() {
    return kind;
  }

  @Override
  public final Optional<Parties> find(UUID id) {
    return jdbc
        .query(
            "SELECT %s AS owner_id, contact_member_id, title FROM %s WHERE id = ? AND %s AND contact_member_id IS NOT NULL"
                .formatted(author, table, open),
            (row, index) ->
                new Parties(
                    row.getObject("owner_id", UUID.class),
                    row.getObject("contact_member_id", UUID.class),
                    row.getString("title"),
                    path + id),
            id)
        .stream()
        .findFirst();
  }

  final boolean isOpenPostOf(UUID owner, UUID id) {
    return !jdbc.queryForList(
            "SELECT id FROM %s WHERE id = ? AND %s = ? AND %s FOR UPDATE"
                .formatted(table, author, open),
            UUID.class,
            id,
            owner)
        .isEmpty();
  }

  final void set(UUID id, @Nullable UUID member) {
    jdbc.update("UPDATE " + table + " SET contact_member_id = ? WHERE id = ?", member, id);
  }

  final void forget(UUID member) {
    jdbc.update(
        "UPDATE " + table + " SET contact_member_id = NULL WHERE contact_member_id = ?", member);
  }
}
