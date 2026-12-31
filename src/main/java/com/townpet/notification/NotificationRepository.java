package com.townpet.notification;

import java.time.Instant;
import java.util.*;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.repository.query.Param;
import org.springframework.lang.Nullable;

interface NotificationRepository extends JpaRepository<NotificationEntity, UUID> {
  @Modifying
  @Query(
      value = """
          INSERT INTO notification
              (id, recipient_member_id, event_id, type, title, body, target_path, created_at)
          VALUES
              (:id, :recipientMemberId, :eventId, :type, :title, :body, :targetPath, CURRENT_TIMESTAMP)
          ON CONFLICT (event_id) DO NOTHING
          """,
      nativeQuery = true)
  int insertIfAbsent(
      @Param("id") UUID id,
      @Param("recipientMemberId") UUID recipientMemberId,
      @Param("eventId") UUID eventId,
      @Param("type") String type,
      @Param("title") String title,
      @Param("body") String body,
      @Param("targetPath") @Nullable String targetPath);

  /** One row for each operator; the id made from the event keeps a replay from adding more. */
  @Modifying
  @Query(
      value = """
          INSERT INTO notification
              (id, recipient_member_id, event_id, type, title, body, target_path, created_at)
          SELECT gen_random_uuid(), member_id,
                 CAST(md5(CAST(:eventId AS text) || CAST(member_id AS text)) AS uuid),
                 :type, :title, :body, :targetPath, CURRENT_TIMESTAMP
            FROM identity_credential WHERE role = 'MODERATOR'
          ON CONFLICT (event_id) DO NOTHING
          """,
      nativeQuery = true)
  int insertForOperators(
      @Param("eventId") UUID eventId,
      @Param("type") String type,
      @Param("title") String title,
      @Param("body") String body,
      @Param("targetPath") String targetPath);

  @Modifying
  @Query(
      "update NotificationEntity n set n.readAt = :now"
          + " where n.recipientMemberId = :memberId and n.readAt is null")
  int markAllRead(@Param("memberId") UUID memberId, @Param("now") Instant now);

  List<NotificationEntity> findTop100ByRecipientMemberIdOrderByCreatedAtDescIdDesc(UUID memberId);

  List<NotificationEntity> findTop100ByRecipientMemberIdAndReadAtIsNullOrderByCreatedAtDescIdDesc(
      UUID memberId);

  long countByRecipientMemberIdAndReadAtIsNull(UUID memberId);
}
