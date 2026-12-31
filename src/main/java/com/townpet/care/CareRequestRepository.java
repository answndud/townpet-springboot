package com.townpet.care;

import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.*;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface CareRequestRepository extends JpaRepository<CareRequestEntity, UUID> {
  @Query(
      """
      select r from CareRequestEntity r
      where r.status = :status and r.hiddenAt is null and r.startsAt > :now
        and (r.startsAt > :after or (r.startsAt = :after and r.id > :afterId))
        and r.requesterMemberId not in :blocked
        and (:everywhere = true or r.neighborhoodId = :neighborhoodId)
      order by r.startsAt, r.id
      """)
  List<CareRequestEntity> findUpcoming(
      @Param("status") CareRequestStatus status,
      @Param("now") Instant now,
      @Param("after") Instant after,
      @Param("afterId") UUID afterId,
      @Param("blocked") Collection<UUID> blocked,
      @Param("everywhere") boolean everywhere,
      @Param("neighborhoodId") UUID neighborhoodId,
      Limit limit);

  Optional<CareRequestEntity> findByIdAndHiddenAtIsNull(UUID id);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  Optional<CareRequestEntity> findForUpdateByIdAndStatusAndHiddenAtIsNull(UUID id, CareRequestStatus status);

  Optional<CareRequestEntity> findByIdAndStatusAndHiddenAtIsNull(UUID id, CareRequestStatus status);
}
