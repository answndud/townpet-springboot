package com.townpet.operations;

import static org.assertj.core.api.Assertions.assertThat;

import com.townpet.support.PostgresSpringTest;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

@PostgresSpringTest
class RetentionCleanupTest {
  @Autowired RetentionCleanup cleanup;
  @Autowired JdbcTemplate jdbc;
  private UUID member;
  private UUID other;

  @BeforeEach
  void createMembers() {
    member = member();
    other = member();
  }

  @Test
  void aDeletedPostGoesWithEverythingAroundItAfterNinetyDays() {
    UUID guest = guest();
    UUID old = publication("DELETED", 91);
    UUID recent = publication("DELETED", 89);
    UUID shown = publication("ACTIVE", 400);
    UUID guestPost = publication("DELETED", 91);
    jdbc.update(
        "UPDATE publication SET author_member_id = NULL, guest_author_id = ? WHERE id = ?",
        guest,
        guestPost);
    for (UUID post : new UUID[] {old, recent, shown}) {
      UUID comment = comment(post, null, "ACTIVE", 400);
      comment(post, comment, "ACTIVE", 400);
      photo("publication_id", null, post);
      jdbc.update(
          "INSERT INTO engagement_reaction (id, publication_id, author_member_id, type, created_at)"
              + " VALUES (gen_random_uuid(), ?, ?, 'LIKE', now())",
          post,
          other);
      jdbc.update(
          "INSERT INTO engagement_bookmark (id, publication_id, member_id, created_at)"
              + " VALUES (gen_random_uuid(), ?, ?, now())",
          post,
          other);
      jdbc.update("INSERT INTO publication_metric (publication_id, view_count) VALUES (?, 3)", post);
    }

    cleanup.deleteExpired();

    assertThat(count("publication WHERE id = ?", old)).isZero();
    assertThat(count("publication WHERE id = ?", guestPost)).isZero();
    assertThat(count("guest_author WHERE id = ?", guest)).isZero();
    assertThat(count("engagement_comment WHERE publication_id = ?", old)).isZero();
    assertThat(count("upload_asset WHERE publication_id = ?", old)).isZero();
    for (UUID post : new UUID[] {recent, shown}) {
      assertThat(count("publication WHERE id = ?", post)).isOne();
      assertThat(count("engagement_comment WHERE publication_id = ?", post)).isEqualTo(2);
      assertThat(count("upload_asset WHERE publication_id = ?", post)).isOne();
      assertThat(count("engagement_reaction WHERE publication_id = ?", post)).isOne();
      assertThat(count("engagement_bookmark WHERE publication_id = ?", post)).isOne();
    }
  }

  @Test
  void aPostTakenDownByAnOperatorStaysForAYear() {
    UUID old = publication("HIDDEN", 366);
    UUID recent = publication("HIDDEN", 364);

    cleanup.deleteExpired();

    assertThat(count("publication WHERE id = ?", old)).isZero();
    assertThat(count("publication WHERE id = ?", recent)).isOne();
  }

  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      value = {
        "MARKETPLACE | market_listing | (id, owner_member_id, kind, title, description, price_krw) VALUES (?, ?, 'SELL', 't', 'd', 1000)",
        "ADOPTION | adoption_listing | (id, publisher_member_id, title, description, species) VALUES (?, ?, 't', 'd', 'dog')",
        "GATHERING | gathering | (id, host_member_id, title, description, location, starts_at, capacity, status, created_at) VALUES (?, ?, 't', 'd', 'l', '2100-01-01Z', 5, 'ACTIVE', now())",
        "CARE_REQUEST | care_request | (id, requester_member_id, title, description, location, starts_at, ends_at, status, created_at, updated_at) VALUES (?, ?, 't', 'd', 'l', '2100-01-01Z', '2100-01-02Z', 'OPEN', now(), now())",
        "VOLUNTEER | volunteer_opportunity | (id, publisher_member_id, title, description, organization, location, starts_at, capacity, status) VALUES (?, ?, 't', 'd', 'o', 'l', '2100-01-01Z', 5, 'OPEN')",
        "LOST_FOUND | lost_found_alert | (id, reporter_member_id, kind, title, description, last_seen_at, approx_location, status, resolution_outcome) VALUES (?, ?, 'LOST', 't', 'd', '2026-01-01Z', 'POINT(127 37)', 'RESOLVED', 'r')"
      })
  void theTextOfOtherDeletedPostsIsErased(String kind, String table, String insert) {
    UUID old = UUID.randomUUID();
    UUID recent = UUID.randomUUID();
    UUID takenDown = UUID.randomUUID();
    UUID recentlyTakenDown = UUID.randomUUID();
    for (UUID id : new UUID[] {old, recent, takenDown, recentlyTakenDown}) {
      jdbc.update("INSERT INTO " + table + " " + insert, id, member);
      contentComment(kind, id);
      if (!kind.equals("GATHERING") && !kind.equals("CARE_REQUEST") && !kind.equals("VOLUNTEER")) {
        photo("content_id", kind, id);
      }
    }
    String delete = "UPDATE " + table + " SET hidden_at = now() - ? * interval '1 day'";
    jdbc.update(delete + ", deleted_at = now() - interval '91 days' WHERE id = ?", 91, old);
    jdbc.update(delete + ", deleted_at = now() - interval '89 days' WHERE id = ?", 89, recent);
    jdbc.update(delete + " WHERE id = ?", 366, takenDown);
    jdbc.update(delete + " WHERE id = ?", 364, recentlyTakenDown);

    cleanup.deleteExpired();
    cleanup.deleteExpired();

    for (UUID id : new UUID[] {old, takenDown}) {
      assertThat(
              count(
                  table + " WHERE title = '삭제된 글' AND deleted_at IS NOT NULL"
                      + " AND version = 1 AND id = ?",
                  id))
          .isOne();
      assertThat(count("engagement_comment WHERE content_id = ?", id)).isZero();
      assertThat(count("upload_asset WHERE content_id = ?", id)).isZero();
    }
    for (UUID id : new UUID[] {recent, recentlyTakenDown}) {
      assertThat(count(table + " WHERE title = 't' AND description = 'd' AND id = ?", id)).isOne();
      assertThat(count("engagement_comment WHERE content_id = ?", id)).isOne();
    }
  }

  @Test
  void aDeletedCommentKeepsItsPlaceOnlyWhileItHasAnswers() {
    UUID post = publication("ACTIVE", 1);
    UUID alone = comment(post, null, "DELETED", 91);
    UUID answered = comment(post, null, "DELETED", 91);
    UUID answer = comment(post, answered, "ACTIVE", 91);
    UUID recent = comment(post, null, "DELETED", 89);
    UUID byModerator = comment(post, null, "MODERATOR_DELETED", 800);
    UUID byModeratorLately = comment(post, null, "MODERATOR_DELETED", 800);
    action("COMMENT", byModerator, null, 366);
    action("COMMENT", byModeratorLately, null, 100);

    cleanup.deleteExpired();

    assertThat(count("engagement_comment WHERE id = ?", alone)).isZero();
    assertThat(count("engagement_comment WHERE id = ?", byModerator)).isZero();
    assertThat(body(answered)).isEqualTo(RetentionCleanup.ERASED);
    assertThat(body(answer)).isEqualTo("댓글");
    assertThat(body(recent)).isEqualTo("댓글");
    assertThat(body(byModeratorLately)).isEqualTo("댓글");
  }

  @Test
  void anExactLocationAndTheRecordOfWhoSawItHaveTheirOwnPeriods() {
    UUID alert = alert();
    UUID deletedAlert = alert();
    jdbc.update(
        "UPDATE lost_found_alert SET hidden_at = now(), deleted_at = now() WHERE id = ?",
        deletedAlert);
    UUID old = sighting(alert, 91);
    UUID recent = sighting(alert, 89);
    UUID ofDeletedAlert = sighting(deletedAlert, 1);
    for (int days : new int[] {184, 182}) {
      jdbc.update(
          "INSERT INTO lost_found_location_access_audit (id, sighting_id, viewer_member_id,"
              + " accessed_at) VALUES (gen_random_uuid(), ?, ?, now() - ? * interval '1 day')",
          old,
          member,
          days);
    }

    cleanup.deleteExpired();

    String exact =
        "lost_found_sighting_report WHERE exact_location IS NOT NULL"
            + " AND visibility = 'OWNER_ONLY_EXACT' AND id = ?";
    assertThat(count(exact, old)).isZero();
    assertThat(count(exact, ofDeletedAlert)).isZero();
    assertThat(count(exact, recent)).isOne();
    assertThat(count("lost_found_sighting_report WHERE description = 'd' AND id = ?", old)).isOne();
    assertThat(count("lost_found_location_access_audit WHERE sighting_id = ?", old)).isOne();
  }

  @Test
  void aSightingGoesWithItsAlertButNotForWhatTheAlertSays() {
    UUID alive = alert();
    UUID deleted = alert();
    jdbc.update(
        "UPDATE lost_found_alert SET description = ? WHERE id = ?", RetentionCleanup.ERASED, alive);
    jdbc.update(
        "UPDATE lost_found_alert SET hidden_at = now() - interval '91 days',"
            + " deleted_at = now() - interval '91 days' WHERE id = ?",
        deleted);
    UUID kept = sighting(alive, 1);
    UUID erased = sighting(deleted, 1);

    cleanup.deleteExpired();

    String text = "lost_found_sighting_report WHERE description = 'd' AND id = ?";
    assertThat(count(text, kept)).isOne();
    assertThat(count(text, erased)).isZero();
  }

  @Test
  void aNotificationAndTheCopyInItsEventAreForgotten() {
    UUID old = notification(91);
    UUID recent = notification(89);
    UUID sent = event(8, 8);
    UUID sentLately = event(8, 6);
    UUID waiting = event(89, null);
    UUID givenUp = event(91, null);

    cleanup.deleteExpired();

    assertThat(count("notification WHERE id = ?", old)).isZero();
    assertThat(count("notification WHERE id = ?", recent)).isOne();
    assertThat(count("event_publication WHERE id = ?", sent)).isZero();
    assertThat(count("event_publication WHERE id = ?", sentLately)).isOne();
    assertThat(count("event_publication WHERE id = ?", waiting)).isOne();
    assertThat(count("event_publication WHERE id = ?", givenUp)).isZero();
  }

  @Test
  void statisticsGoAfterAYear() {
    for (int days : new int[] {366, 364}) {
      jdbc.update(
          "INSERT INTO acquisition_event (id, event_name, route, created_at)"
              + " VALUES (gen_random_uuid(), 'kept-a-year', '/', now() - ? * interval '1 day')",
          days);
      jdbc.update(
          "INSERT INTO web_vital_metric (id, metric_name, metric_value, route, observed_at)"
              + " VALUES (gen_random_uuid(), 'LCP', 1, '/', now() - ? * interval '1 day')",
          days);
    }

    cleanup.deleteExpired();

    assertThat(count("acquisition_event WHERE event_name = 'kept-a-year'")).isOne();
    assertThat(count("web_vital_metric")).isOne();
  }

  @Test
  void aFileThatNoPostHasGoesADayAfterItsUploadEnded() {
    UUID post = publication("ACTIVE", 400);
    photo("publication_id", null, post);
    jdbc.update(
        "UPDATE upload_asset SET expires_at = now() - interval '400 days' WHERE publication_id = ?",
        post);
    UUID uploading = unusedFile("UPLOADING", 25);
    UUID ready = unusedFile("READY", 25);
    UUID recent = unusedFile("READY", 23);

    cleanup.deleteExpired();

    assertThat(count("upload_asset WHERE id = ?", uploading)).isZero();
    assertThat(count("upload_asset WHERE id = ?", ready)).isZero();
    assertThat(count("upload_asset WHERE id = ?", recent)).isOne();
    assertThat(count("upload_asset WHERE publication_id = ?", post)).isOne();
  }

  private UUID unusedFile(String status, int hoursAgo) {
    UUID id = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO upload_asset (id, owner_member_id, object_key, checksum_sha256, content_type,"
            + " byte_size, status, expires_at, created_at, updated_at)"
            + " VALUES (?, ?, ?, ?, 'image/png', 10, ?, now() - ? * interval '1 hour', now(), now())",
        id,
        member,
        "uploads/" + id,
        "0".repeat(64),
        status,
        hoursAgo);
    return id;
  }

  @Test
  void aBrokenPageIsForgottenAfterThirtyDays() {
    UUID old = UUID.randomUUID();
    UUID recent = UUID.randomUUID();
    String insert =
        "INSERT INTO client_error (id, name, route, created_at)"
            + " VALUES (?, 'TypeError', '/', now() - ? * interval '1 day')";
    jdbc.update(insert, old, 31);
    jdbc.update(insert, recent, 29);

    cleanup.deleteExpired();

    assertThat(count("client_error WHERE id = ?", old)).isZero();
    assertThat(count("client_error WHERE id = ?", recent)).isOne();
  }

  @Test
  void finishedRecordsGoAfterAYearButOpenOnesAndSuspensionsStay() {
    UUID suspended = member();
    jdbc.update(
        "INSERT INTO identity_credential (id, member_id, email, password_hash, enabled)"
            + " VALUES (gen_random_uuid(), ?, ?, 'x', FALSE)",
        suspended,
        suspended + "@townpet.local");
    UUID oldAction = action("MEMBER", member, member, 366);
    UUID recentAction = action("MEMBER", member, member, 364);
    UUID suspension = action("MEMBER", suspended, suspended, 800);
    UUID finished = report("REVIEWED", 366);
    UUID finishedLately = report("REVIEWED", 364);
    UUID open = report("OPEN", 800);
    UUID answered = inquiry("REVIEWED", 366);
    UUID waiting = inquiry("OPEN", 800);

    cleanup.deleteExpired();

    assertThat(count("moderation_action WHERE id = ?", oldAction)).isZero();
    assertThat(count("moderation_action WHERE id = ?", recentAction)).isOne();
    assertThat(count("moderation_action WHERE id = ?", suspension)).isOne();
    assertThat(count("trust_report WHERE id = ?", finished)).isZero();
    assertThat(count("trust_report WHERE id = ?", finishedLately)).isOne();
    assertThat(count("trust_report WHERE id = ?", open)).isOne();
    assertThat(count("correction_request WHERE id = ?", answered)).isZero();
    assertThat(count("correction_request WHERE id = ?", waiting)).isOne();
  }

  private int count(String from, Object... values) {
    Integer found = jdbc.queryForObject("SELECT COUNT(*) FROM " + from, Integer.class, values);
    return found == null ? 0 : found;
  }

  private String body(UUID comment) {
    return jdbc.queryForObject(
        "SELECT body FROM engagement_comment WHERE id = ?", String.class, comment);
  }

  private UUID member() {
    UUID id = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO member_account (id, email, nickname) VALUES (?, ?, ?)",
        id,
        id + "@townpet.local",
        "m" + id.toString().substring(0, 12));
    return id;
  }

  private UUID guest() {
    UUID id = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO guest_author (id, public_id, management_password_hash) VALUES (?, ?, 'x')",
        id,
        UUID.randomUUID());
    return id;
  }

  private UUID publication(String lifecycle, int days) {
    UUID id = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO publication (id, author_member_id, type, title, body, lifecycle, created_at,"
            + " updated_at, version) VALUES (?, ?, 'FREE_BOARD', 't', 'b', ?,"
            + " now() - interval '900 days', now() - ? * interval '1 day', 0)",
        id,
        member,
        lifecycle,
        days);
    return id;
  }

  private UUID comment(UUID post, UUID parent, String lifecycle, int days) {
    UUID id = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO engagement_comment (id, publication_id, author_member_id, parent_comment_id,"
            + " body, lifecycle, created_at, updated_at, version) VALUES (?, ?, ?, ?, '댓글', ?,"
            + " now() - interval '900 days', now() - ? * interval '1 day', 0)",
        id,
        post,
        other,
        parent,
        lifecycle,
        days);
    return id;
  }

  private void contentComment(String kind, UUID content) {
    jdbc.update(
        "INSERT INTO engagement_comment (id, content_kind, content_id, author_member_id, body,"
            + " lifecycle, created_at, updated_at, version)"
            + " VALUES (gen_random_uuid(), ?, ?, ?, '댓글', 'ACTIVE', now(), now(), 0)",
        kind,
        content,
        other);
  }

  private void photo(String column, String kind, UUID post) {
    jdbc.update(
        "INSERT INTO upload_asset (id, owner_member_id, object_key, checksum_sha256, content_type,"
            + " byte_size, status, content_kind, "
            + column
            + ", expires_at, created_at, updated_at) VALUES (gen_random_uuid(), ?, ?, ?,"
            + " 'image/png', 10, 'ATTACHED', ?, ?, now(), now(), now())",
        member,
        "uploads/" + UUID.randomUUID(),
        "0".repeat(64),
        kind,
        post);
  }

  private UUID alert() {
    UUID id = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO lost_found_alert (id, reporter_member_id, kind, title, description,"
            + " last_seen_at, approx_location)"
            + " VALUES (?, ?, 'LOST', 't', 'd', '2026-01-01Z', 'POINT(127 37)')",
        id,
        member);
    return id;
  }

  private UUID sighting(UUID alert, int days) {
    UUID id = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO lost_found_sighting_report (id, alert_id, reporter_member_id, seen_at,"
            + " description, approx_location, exact_location, visibility, created_at)"
            + " VALUES (?, ?, ?, '2026-01-02Z', 'd', 'POINT(127 37)', 'POINT(127.01 37.01)',"
            + " 'OWNER_ONLY_EXACT', now() - ? * interval '1 day')",
        id,
        alert,
        other,
        days);
    return id;
  }

  private UUID action(String type, UUID target, UUID targetMember, int days) {
    UUID id = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO moderation_action (id, actor_member_id, target_member_id, target_type,"
            + " target_id, action, reason, created_at)"
            + " VALUES (?, ?, ?, ?, ?, 'SANCTION', 'r', now() - ? * interval '1 day')",
        id,
        other,
        targetMember,
        type,
        target,
        days);
    return id;
  }

  private UUID notification(int days) {
    UUID id = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO notification (id, event_id, recipient_member_id, type, title, body,"
            + " created_at) VALUES (?, gen_random_uuid(), ?, 'MODERATION', 't', 'b', now() - ? * interval '1 day')",
        id,
        member,
        days);
    return id;
  }

  private UUID event(int publishedDays, Integer completedDays) {
    UUID id = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO event_publication (id, event_type, listener_id, serialized_event,"
            + " completion_attempts, publication_date, completion_date) VALUES (?, 't', 'l', '{}', 3,"
            + " now() - ? * interval '1 day', now() - CAST(? AS integer) * interval '1 day')",
        id,
        publishedDays,
        completedDays);
    return id;
  }

  private UUID report(String status, int days) {
    UUID id = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO trust_report (id, reporter_member_id, target_type, target_id, reason, status,"
            + " created_at, reviewed_at) VALUES (?, ?, 'PUBLICATION', gen_random_uuid(), 'SPAM', ?,"
            + " now() - interval '900 days', now() - ? * interval '1 day')",
        id,
        member,
        status,
        days);
    return id;
  }

  private UUID inquiry(String status, int days) {
    UUID id = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO correction_request (id, member_id, title, body, status, created_at, handled_at)"
            + " VALUES (?, ?, 't', 'b', ?, now() - interval '900 days',"
            + " now() - ? * interval '1 day')",
        id,
        member,
        status,
        days);
    return id;
  }
}
