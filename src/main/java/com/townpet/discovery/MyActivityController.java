package com.townpet.discovery;

import com.townpet.common.CurrentMember;
import com.townpet.common.MemberOnly;
import com.townpet.common.PageCursor;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * What the signed-in member wrote outside the free boards, and what they joined or applied to.
 * Like the public feed this only reads the tables of the other modules. Unlike the feed it keeps
 * finished and cancelled posts, and it leaves out what a moderator hid.
 */
@RestController
class MyActivityController {
  /** A gathering or a care request that is over keeps its status, so the date decides. */
  static final String GATHERING_STATUS =
      "CASE WHEN g.status = 'CANCELLED' THEN 'CANCELLED' WHEN g.starts_at <= CURRENT_TIMESTAMP THEN 'ENDED'"
          + " WHEN (SELECT count(*) FROM gathering_participant seat WHERE seat.gathering_id = g.id) >= g.capacity THEN 'FULL'"
          + " ELSE 'OPEN' END";

  private static final String CARE_STATUS =
      "CASE WHEN r.status = 'OPEN' AND r.starts_at <= CURRENT_TIMESTAMP THEN 'EXPIRED'"
          + " WHEN EXISTS (SELECT 1 FROM care_assignment done WHERE done.request_id = r.id AND done.status = 'COMPLETED') THEN 'COMPLETED'"
          + " WHEN r.status = 'MATCHED' AND r.ends_at <= CURRENT_TIMESTAMP THEN 'ENDED' ELSE r.status END";

  private static final String VOLUNTEER_STATUS =
      "CASE WHEN o.status = 'CLOSED' THEN 'CANCELLED' WHEN o.starts_at <= CURRENT_TIMESTAMP THEN 'ENDED' ELSE o.status END";

  private static final String WRITTEN =
      """
      SELECT id, 'MARKETPLACE' AS kind, title, status, created_at, '/marketplace/' || id AS target_path
        FROM market_listing WHERE owner_member_id = ? AND hidden_at IS NULL
      UNION ALL SELECT id, 'ADOPTION', title, status, created_at, '/adoptions/' || id
        FROM adoption_listing WHERE publisher_member_id = ? AND hidden_at IS NULL
      UNION ALL SELECT id, 'LOST_FOUND', title, status, created_at, '/lost-found/' || id
        FROM lost_found_alert WHERE reporter_member_id = ? AND hidden_at IS NULL
      UNION ALL SELECT g.id, 'GATHERING', g.title, :gathering, g.created_at, '/gatherings/' || g.id
        FROM gathering g WHERE g.host_member_id = ? AND g.hidden_at IS NULL
      UNION ALL SELECT r.id, 'CARE_REQUEST', r.title, :care, r.created_at, '/care/' || r.id
        FROM care_request r WHERE r.requester_member_id = ? AND r.hidden_at IS NULL
      UNION ALL SELECT o.id, 'VOLUNTEER', o.title, :volunteer, o.created_at, '/volunteer/' || o.id
        FROM volunteer_opportunity o WHERE o.publisher_member_id = ? AND o.hidden_at IS NULL
      UNION ALL SELECT id, 'HOSPITAL_REVIEW', hospital_name, 'ACTIVE', created_at, '/hospital-reviews/' || id
        FROM hospital_review WHERE author_member_id = ? AND hidden_at IS NULL
      """
          .replace(":gathering", GATHERING_STATUS)
          .replace(":care", CARE_STATUS)
          .replace(":volunteer", VOLUNTEER_STATUS);
  private static final String JOINED =
      """
      SELECT p.id, 'GATHERING' AS kind, g.title, CASE WHEN g.status = 'CANCELLED' THEN 'CANCELLED' WHEN g.starts_at <= CURRENT_TIMESTAMP THEN 'ENDED' ELSE 'JOINED' END AS status,
             p.joined_at AS created_at, '/gatherings/' || g.id AS target_path
        FROM gathering_participant p JOIN gathering g ON g.id = p.gathering_id
        WHERE p.member_id = ? AND g.hidden_at IS NULL
      UNION ALL SELECT a.id, 'CARE_REQUEST', r.title, CASE WHEN r.status = 'CANCELLED' THEN 'CANCELLED'
               WHEN a.status = 'PENDING' AND r.starts_at <= CURRENT_TIMESTAMP THEN 'EXPIRED'
               WHEN a.status = 'ACCEPTED' AND :care IN ('COMPLETED', 'ENDED') THEN :care ELSE a.status END,
             a.created_at, '/care/' || r.id
        FROM care_application a JOIN care_request r ON r.id = a.request_id
        WHERE a.applicant_member_id = ? AND r.hidden_at IS NULL
      UNION ALL SELECT a.id, 'VOLUNTEER', o.title, CASE WHEN o.status = 'CLOSED' THEN 'CANCELLED' WHEN o.starts_at > CURRENT_TIMESTAMP THEN a.status
               WHEN a.status = 'PENDING' THEN 'EXPIRED' WHEN a.status = 'ACCEPTED' THEN 'ENDED' ELSE a.status END,
             a.created_at, '/volunteer/' || o.id
        FROM volunteer_application a JOIN volunteer_opportunity o ON o.id = a.opportunity_id
        WHERE a.applicant_member_id = ? AND o.hidden_at IS NULL
      UNION ALL SELECT id, 'MARKETPLACE', title, status, updated_at, '/marketplace/' || id
        FROM market_listing WHERE buyer_member_id = ? AND hidden_at IS NULL
      UNION ALL SELECT id, 'ADOPTION', title, status, updated_at, '/adoptions/' || id
        FROM adoption_listing WHERE contact_member_id = ? AND hidden_at IS NULL
      UNION ALL SELECT id, 'LOST_FOUND', title, status, updated_at, '/lost-found/' || id
        FROM lost_found_alert WHERE contact_member_id = ? AND hidden_at IS NULL
      """
          .replace(":care", CARE_STATUS);

  private final JdbcTemplate jdbc;

  MyActivityController(JdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  @GetMapping("/api/v1/members/me/activity")
  @MemberOnly
  Page list(
      @CurrentMember UUID member,
      @RequestParam(defaultValue = "false") boolean joined,
      @RequestParam(required = false) @Nullable String cursor,
      @RequestParam(defaultValue = "50") int limit) {
    PageCursor.requireLimit(limit, 100);
    String sources = joined ? JOINED : WRITTEN;
    List<Object> arguments = new ArrayList<>();
    sources.chars().filter(character -> character == '?').forEach(ignored -> arguments.add(member));
    String after = "";
    if (cursor != null && !cursor.isBlank()) {
      PageCursor position = PageCursor.decode(cursor);
      after = " WHERE (created_at, id) < (?, ?)";
      arguments.add(Timestamp.from(position.createdAt()));
      arguments.add(position.id());
    }
    arguments.add(limit + 1);
    List<Item> rows =
        jdbc.query(
            "SELECT * FROM (" + sources + ") activity" + after + " ORDER BY created_at DESC, id DESC LIMIT ?",
            MyActivityController::item,
            arguments.toArray());
    List<Item> page = rows.size() > limit ? rows.subList(0, limit) : rows;
    String next =
        rows.size() > limit
            ? new PageCursor(page.getLast().createdAt(), page.getLast().id()).encode()
            : null;
    return new Page(List.copyOf(page), next);
  }

  static Item item(ResultSet rs, int row) throws SQLException {
    return new Item(
        rs.getObject("id", UUID.class),
        rs.getString("kind"),
        rs.getString("title"),
        rs.getString("status"),
        rs.getTimestamp("created_at").toInstant(),
        rs.getString("target_path"));
  }

  record Page(List<Item> items, @Nullable String nextCursor) {}

  record Item(
      UUID id, String kind, String title, String status, Instant createdAt, String targetPath) {}
}
