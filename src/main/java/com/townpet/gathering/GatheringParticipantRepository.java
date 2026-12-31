package com.townpet.gathering;

import java.sql.Timestamp;
import java.util.*;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface GatheringParticipantRepository extends JpaRepository<GatheringParticipantEntity, UUID> {
  long countByGatheringId(UUID gatheringId);

  List<GatheringParticipantEntity> findAllByGatheringIdOrderByJoinedAtAsc(UUID gatheringId);

  @Query("select p.gatheringId as gatheringId, count(p) as participantCount from GatheringParticipantEntity p where p.gatheringId in :gatheringIds group by p.gatheringId")
  List<ParticipantCount> countByGatheringIdIn(@Param("gatheringIds") Collection<UUID> gatheringIds);

  Optional<GatheringParticipantEntity> findByGatheringIdAndMemberId(
      UUID gatheringId, UUID memberId);

  @Modifying
  @Query(
      value =
          "INSERT INTO gathering_removal (gathering_id, member_id, removed_at)"
              + " VALUES (:gatheringId, :memberId, :removedAt) ON CONFLICT DO NOTHING",
      nativeQuery = true)
  void recordRemoval(
      @Param("gatheringId") UUID gatheringId,
      @Param("memberId") UUID memberId,
      @Param("removedAt") Timestamp removedAt);

  @Query(
      value =
          "SELECT EXISTS (SELECT 1 FROM gathering_removal"
              + " WHERE gathering_id = :gatheringId AND member_id = :memberId)",
      nativeQuery = true)
  boolean wasRemoved(@Param("gatheringId") UUID gatheringId, @Param("memberId") UUID memberId);

  interface ParticipantCount {
    UUID getGatheringId();
    long getParticipantCount();
  }
}
