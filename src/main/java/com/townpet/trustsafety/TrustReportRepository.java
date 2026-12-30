package com.townpet.trustsafety;

import java.util.*;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface TrustReportRepository extends JpaRepository<TrustReportEntity, UUID> {
  Optional<TrustReportEntity> findByReporterMemberIdAndTargetTypeAndTargetId(
      UUID reporter, String type, UUID target);

  List<TrustReportEntity> findTop100ByStatusOrderByCreatedAtAscIdAsc(String status);

  /** Reports settled before the time was recorded come last. */
  @Query(
      "select r from TrustReportEntity r where r.status = :status"
          + " order by r.reviewedAt desc nulls last, r.id desc")
  List<TrustReportEntity> findLastReviewed(@Param("status") String status, Limit limit);

  int countByTargetTypeAndTargetIdAndStatus(String type, UUID target, String status);
}
