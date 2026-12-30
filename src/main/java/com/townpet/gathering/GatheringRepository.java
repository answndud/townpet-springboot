package com.townpet.gathering;

import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.*;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;

interface GatheringRepository extends JpaRepository<GatheringEntity, UUID> {
  List<GatheringEntity> findTop100ByStatusAndHiddenAtIsNullAndStartsAtAfterOrderByStartsAtAscIdAsc(
      GatheringStatus status, Instant startsAt);

  Optional<GatheringEntity> findByIdAndHiddenAtIsNull(UUID id);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select g from GatheringEntity g where g.id = :id and g.hiddenAt is null")
  Optional<GatheringEntity> findForUpdate(@Param("id") UUID id);
}
