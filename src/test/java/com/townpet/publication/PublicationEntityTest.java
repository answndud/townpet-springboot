package com.townpet.publication;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class PublicationEntityTest {
  private static final UUID AUTHOR = UUID.fromString("00000000-0000-4000-8000-000000000b01");
  private static final Instant NOW = Instant.parse("2026-02-03T04:05:06Z");

  @Test
  void moderationCannotHideOrRevealADeletedPublication() {
    PublicationEntity publication = new PublicationEntity(AUTHOR, "제목", "본문", NOW);
    publication.delete(NOW);

    assertThrows(PublicationStateConflictException.class, () -> publication.makeVisible(NOW));
    assertEquals(PublicationLifecycle.DELETED, publication.getLifecycle());
    // Hiding must fail too: otherwise deleted -> hidden -> visible would bring the post back.
    assertThrows(PublicationStateConflictException.class, () -> publication.hide(NOW));
    assertEquals(PublicationLifecycle.DELETED, publication.getLifecycle());
  }

  @Test
  void moderationCanHideAndRevealAnExistingPublication() {
    PublicationEntity publication = new PublicationEntity(AUTHOR, "제목", "본문", NOW);

    publication.hide(NOW);
    assertEquals(PublicationLifecycle.HIDDEN, publication.getLifecycle());
    publication.makeVisible(NOW);
    assertEquals(PublicationLifecycle.ACTIVE, publication.getLifecycle());
  }
}
