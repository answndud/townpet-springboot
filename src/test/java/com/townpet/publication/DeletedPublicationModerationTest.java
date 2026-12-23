package com.townpet.publication;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest(
    properties = {
      "spring.datasource.url=jdbc:h2:mem:deleted-publication;MODE=PostgreSQL;DB_CLOSE_DELAY=-1;INIT=CREATE DOMAIN IF NOT EXISTS CITEXT AS VARCHAR(320)",
      "spring.datasource.username=sa",
      "spring.datasource.password=",
      "spring.jpa.hibernate.ddl-auto=create-drop",
      "spring.flyway.enabled=false",
      "spring.sql.init.mode=always",
      "spring.sql.init.schema-locations=classpath:security-rate-limit-h2.sql",
      "spring.session.jdbc.initialize-schema=always",
      "spring.modulith.events.jdbc.schema-initialization.enabled=true"
    })
@ActiveProfiles("test")
@Tag("integration")
@WithMockUser(roles = "MODERATOR")
class DeletedPublicationModerationTest {
  private static final UUID AUTHOR = UUID.fromString("00000000-0000-4000-8000-000000000c01");
  private static final UUID MODERATOR = UUID.fromString("00000000-0000-4000-8000-000000000c02");

  @Autowired PublicationModerationController moderation;
  @Autowired PublicationService service;
  @Autowired PublicationRepository publications;
  @Autowired JdbcTemplate jdbc;

  @BeforeEach
  void createActionTable() {
    jdbc.execute(
        """
        CREATE TABLE IF NOT EXISTS moderation_action (
            id UUID PRIMARY KEY,
            actor_member_id UUID NOT NULL,
            target_member_id UUID,
            target_type VARCHAR(30) NOT NULL,
            target_id UUID,
            action VARCHAR(40) NOT NULL,
            reason VARCHAR(500),
            created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
        )
        """);
  }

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
    // The bulk restore records no action for the individual publication.
    service.setAuthorContentVisibility(AUTHOR, true);
    service.delete(AUTHOR, id, version(id));

    service.restore(AUTHOR, id, version(id));

    assertEquals(PublicationLifecycle.ACTIVE, find(id).getLifecycle());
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
