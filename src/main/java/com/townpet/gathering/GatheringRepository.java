package com.townpet.gathering;

import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.*;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;

interface GatheringRepository extends JpaRepository<GatheringEntity, UUID> {
  @Query(
      """
      select r from GatheringEntity r
      where r.status = :status and r.hiddenAt is null and r.startsAt > :now
        and (r.startsAt > :after or (r.startsAt = :after and r.id > :afterId))
        and r.hostMemberId not in :blocked
        and (:everywhere = true or r.neighborhoodId = :neighborhoodId)
      order by r.startsAt, r.id
      """)
  List<GatheringEntity> findUpcoming(
      @Param("status") GatheringStatus status,
      @Param("now") Instant now,
      @Param("after") Instant after,
      @Param("afterId") UUID afterId,
      @Param("blocked") Collection<UUID> blocked,
      @Param("everywhere") boolean everywhere,
      @Param("neighborhoodId") UUID neighborhoodId,
      Limit limit);

  Optional<GatheringEntity> findByIdAndHiddenAtIsNull(UUID id);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select g from GatheringEntity g where g.id = :id and g.hiddenAt is null")
  Optional<GatheringEntity> findForUpdate(@Param("id") UUID id);
}
