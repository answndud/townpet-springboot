package com.townpet.publication;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.townpet.support.PostgresSpringTest;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.test.context.support.WithMockUser;

@PostgresSpringTest
@WithMockUser(roles = "MODERATOR")
class DeletedPublicationModerationTest {
  private static final UUID AUTHOR = UUID.fromString("00000000-0000-4000-8000-000000000201");
  private static final UUID MODERATOR = UUID.fromString("00000000-0000-4000-8000-000000000204");

  @Autowired PublicationModerationController moderation;
  @Autowired PublicationService service;
  @Autowired PublicationRepository publications;
  @Autowired JdbcTemplate jdbc;

  @Test
  void hidingADeletedPublicationStopsItsAuthorFromRestoringIt() {
    UUID id = newPublication();
    service.delete(AUTHOR, id, version(id));

    setVisible(id, false);

    assertThrows(
        PublicationStateConflictException.class, () -> service.restore(AUTHOR, id, version(id)));
    assertThrows(PublicationStateConflictException.class, () -> setVisible(id, true));
    assertEquals(PublicationLifecycle.DELETED, find(id).getLifecycle());
  }

  @Test
  void anEarlierLiftedHideDoesNotStopTheAuthorFromRestoring() {
    UUID id = newPublication();
    setVisible(id, false);
    setVisible(id, true);
    service.delete(AUTHOR, id, version(id));

    service.restore(AUTHOR, id, version(id));

    assertEquals(PublicationLifecycle.ACTIVE, find(id).getLifecycle());
  }

  @Test
  void aBulkRestoreLeavesPostsThatWereHiddenOneByOne() {
    UUID hiddenAlone = newPublication();
    UUID hiddenInBulk = newPublication();
    setVisible(hiddenAlone, false);
    bulk(false);

    bulk(true);

    assertEquals(PublicationLifecycle.HIDDEN, find(hiddenAlone).getLifecycle());
    assertEquals(PublicationLifecycle.ACTIVE, find(hiddenInBulk).getLifecycle());
  }

  @Test
  void aBulkHideStopsTheAuthorFromRestoringAnAlreadyDeletedPostUntilItIsLifted() {
    UUID id = newPublication();
    service.delete(AUTHOR, id, version(id));
    bulk(false);
    assertThrows(
        PublicationStateConflictException.class, () -> service.restore(AUTHOR, id, version(id)));

    bulk(true);
    service.restore(AUTHOR, id, version(id));

    assertEquals(PublicationLifecycle.ACTIVE, find(id).getLifecycle());
  }

  @Test
  void aModeratorCanTakeDownAGuestPostAndBringItBack() {
    UUID guest = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO guest_author (id, public_id, management_password_hash) VALUES (?, ?, 'x')",
        guest,
        UUID.randomUUID());
    UUID id =
        publications
            .save(
                PublicationEntity.forGuest(
                    guest, PublicationType.FREE_BOARD, null, "광고", "본문", Instant.parse("2026-02-03T04:05:06Z")))
            .getId();

    setVisible(id, false);

    assertEquals(PublicationLifecycle.HIDDEN, find(id).getLifecycle());
    assertEquals(
        0,
        jdbc.queryForObject(
            "SELECT count(*) FROM townpet_public_feed_item WHERE source_id = ?",
            Integer.class,
            id));
    PublicationModerationController.HiddenPost listed =
        moderation.hidden().stream().filter(post -> post.id().equals(id)).findFirst().orElseThrow();
    assertEquals("신고 검토", listed.reason());
    assertTrue(listed.guest());

    setVisible(id, true);

    assertEquals(PublicationLifecycle.ACTIVE, find(id).getLifecycle());
    assertTrue(moderation.hidden().stream().noneMatch(post -> post.id().equals(id)));
  }

  /** Does what the member moderation endpoint does: changes the posts, then records the action. */
  /** Takes the time from this JVM, as the service does: the clock of the database may lag. */
  private void bulk(boolean visible) {
    service.setAuthorContentVisibility(AUTHOR, visible);
    jdbc.update(
        "INSERT INTO moderation_action (id, actor_member_id, target_member_id, target_type,"
            + " target_id, action, created_at) VALUES (?, ?, ?, 'MEMBER', ?, ?, ?)",
        UUID.randomUUID(),
        MODERATOR,
        AUTHOR,
        AUTHOR,
        visible ? "RESTORE_CONTENT" : "HIDE_CONTENT",
        Timestamp.from(Instant.now()));
  }

  private UUID newPublication() {
    return publications
        .save(new PublicationEntity(AUTHOR, "제목", "본문", Instant.parse("2026-02-03T04:05:06Z")))
        .getId();
  }

  private void setVisible(UUID id, boolean visible) {
    moderation.visibility(
        id, new PublicationModerationController.VisibilityRequest(visible, "신고 검토"), MODERATOR);
  }

  private PublicationEntity find(UUID id) {
    return publications.findById(id).orElseThrow();
  }

  private long version(UUID id) {
    return find(id).getVersion();
  }
}
