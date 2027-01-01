package com.townpet.care;

import java.util.*;
import org.springframework.data.jpa.repository.JpaRepository;

interface CareAssignmentRepository extends JpaRepository<CareAssignmentEntity, UUID> {
  /** A request has another assignment when an earlier caregiver cancelled. */
  Optional<CareAssignmentEntity> findFirstByRequestIdOrderByCreatedAtDescIdDesc(UUID requestId);

  boolean existsByRequestIdAndStatusNot(UUID requestId, CareAssignmentStatus status);
}
