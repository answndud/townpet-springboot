package com.townpet.care;

import jakarta.persistence.LockModeType;
import java.util.*;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

interface CareRequestRepository extends JpaRepository<CareRequestEntity, UUID> {
  List<CareRequestEntity> findTop100ByStatusAndHiddenAtIsNullAndStartsAtAfterOrderByStartsAtAscIdAsc(
      CareRequestStatus status, java.time.Instant startsAt);

  Optional<CareRequestEntity> findByIdAndHiddenAtIsNull(UUID id);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  Optional<CareRequestEntity> findForUpdateByIdAndStatusAndHiddenAtIsNull(UUID id, CareRequestStatus status);

  Optional<CareRequestEntity> findByIdAndStatusAndHiddenAtIsNull(UUID id, CareRequestStatus status);
}
