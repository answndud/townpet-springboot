package com.townpet.common;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;

/** Posts that their author deletes through the {@code deleted_at} column, and operators still see. */
public abstract class DeletableTable extends ModeratedTable implements DeletableContent {
  private final JdbcTemplate jdbc;
  private final String table;

  /** The names go into SQL as they are, so they must be constants. */
  protected DeletableTable(
      JdbcTemplate jdbc, String kind, String table, String author, String title, String body) {
    super(jdbc, kind, table, author, title, body);
    this.jdbc = jdbc;
    this.table = table;
  }

  @Override
  public String notificationType() {
    return kind();
  }

  @Override
  protected String hiddenByModeratorCondition() {
    return "deleted_at IS NULL";
  }

  /** Whether someone is already doing what the post asked for. */
  protected boolean inProgress(UUID id) {
    return false;
  }

  @Override
  public Deleted delete(UUID member, UUID id, Instant now) {
    // Locked before looking at who joined, so that nobody joins in between and is not told.
    if (jdbc.queryForList(
            "SELECT id FROM " + table + " WHERE id = ? AND hidden_at IS NULL FOR UPDATE",
            UUID.class,
            id)
        .isEmpty()) throw new NotFoundException();
    Item post = find(id).orElseThrow(NotFoundException::new);
    if (!post.authorMemberId().equals(member)) throw new NotAuthorException();
    if (inProgress(id)) throw new InProgressException();
    Set<UUID> involved = involvedMembers(id);
    Timestamp time = Timestamp.from(now);
    jdbc.update(
        "UPDATE " + table + " SET hidden_at = ?, deleted_at = ?, version = version + 1 WHERE id = ?",
        time,
        time,
        id);
    return new Deleted(post.title(), involved);
  }
}
