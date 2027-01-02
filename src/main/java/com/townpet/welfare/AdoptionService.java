package com.townpet.welfare;

import com.townpet.common.ItemPage;
import com.townpet.common.ListFilter;
import com.townpet.common.PageCursor;
import com.townpet.common.UuidV7;
import com.townpet.engagement.api.ContactPartners;
import com.townpet.relationship.api.ContactAgreement.Kind;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AdoptionService {
  private final JdbcTemplate jdbc;
  private final ContactPartners contacts;

  public AdoptionService(JdbcTemplate jdbc, ContactPartners contacts) {
    this.contacts = contacts;
    this.jdbc = jdbc;
  }

  @Transactional
  public Listing create(
      UUID publisher,
      String title,
      String description,
      String species,
      @Nullable String breed,
      @Nullable UUID neighborhoodId) {
    UUID id = UuidV7.randomUuid();
    jdbc.update(
        "INSERT INTO adoption_listing (id, publisher_member_id, neighborhood_id, title, description, species, breed) VALUES (?, ?, ?, ?, ?, ?, ?)",
        id,
        publisher,
        neighborhoodId,
        title.trim(),
        description.trim(),
        species.trim(),
        breed == null ? null : breed.trim());
    return find(id).orElseThrow();
  }

  @Transactional
  Listing update(
      UUID member,
      UUID id,
      long version,
      String title,
      String description,
      String species,
      @Nullable String breed,
      @Nullable UUID neighborhoodId) {
    requireOwned(member, id);
    int updated =
        jdbc.update(
            "UPDATE adoption_listing SET title = ?, description = ?, species = ?, breed = ?, neighborhood_id = ?, updated_at = CURRENT_TIMESTAMP, version = version + 1 WHERE id = ? AND version = ? AND status <> 'CLOSED'",
            title.trim(),
            description.trim(),
            species.trim(),
            breed == null || breed.isBlank() ? null : breed.trim(),
            neighborhoodId,
            id,
            version);
    if (updated != 1) throw new WelfareEditConflictException();
    return find(id).orElseThrow();
  }

  @Transactional
  Listing changeStatus(UUID member, UUID id, long version, String status) {
    requireOwned(member, id);
    if ("ADOPTED".equals(status)) contacts.end(member, Kind.ADOPTION, id);
    int updated =
        jdbc.update(
            "UPDATE adoption_listing SET status = ?, updated_at = CURRENT_TIMESTAMP, version = version + 1 WHERE id = ? AND version = ? AND status <> 'CLOSED'",
            status,
            id,
            version);
    if (updated != 1) throw new WelfareEditConflictException();
    return find(id).orElseThrow();
  }

  private void requireOwned(UUID member, UUID id) {
    Listing listing = find(id).orElseThrow(WelfarePostNotFoundException::new);
    if (!listing.publisherMemberId().equals(member)) throw new WelfareOwnershipException();
  }

  @Transactional(readOnly = true)
  ItemPage<Listing> list(Set<UUID> blocked, @Nullable String cursor, int limit) {
    PageCursor.requireLimit(limit, 50);
    ListFilter filter =
        new ListFilter("hidden_at IS NULL AND status IN ('OPEN', 'RESERVED')")
            .without("publisher_member_id", blocked);
    String sql =
        "SELECT id, publisher_member_id, neighborhood_id, title, description, species, breed, status, created_at, updated_at, version FROM adoption_listing"
            + filter.newestFirst("created_at", cursor, limit);
    return ItemPage.of(
        jdbc.query(sql, (rs, row) -> map(rs), filter.values()),
        limit,
        item -> new PageCursor(item.createdAt(), item.id()));
  }

  @Transactional(readOnly = true)
  public java.util.Optional<Listing> find(UUID id) {
    return jdbc
        .query(
            "SELECT id, publisher_member_id, neighborhood_id, title, description, species, breed, status, created_at, updated_at, version FROM adoption_listing WHERE id = ? AND hidden_at IS NULL",
            (rs, row) -> map(rs),
            id)
        .stream()
        .findFirst();
  }

  private static Listing map(ResultSet rs) throws SQLException {
    return new Listing(
        rs.getObject("id", UUID.class),
        rs.getObject("publisher_member_id", UUID.class),
        rs.getObject("neighborhood_id", UUID.class),
        rs.getString("title"),
        rs.getString("description"),
        rs.getString("species"),
        rs.getString("breed"),
        rs.getString("status"),
        rs.getTimestamp("created_at").toInstant(),
        rs.getTimestamp("updated_at").toInstant(),
        rs.getLong("version"));
  }

  public record Listing(
      UUID id,
      UUID publisherMemberId,
      UUID neighborhoodId,
      String title,
      String description,
      String species,
      String breed,
      String status,
      Instant createdAt,
      Instant updatedAt,
      long version) {}
}
