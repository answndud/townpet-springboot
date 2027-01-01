package com.townpet.trustsafety;

import java.time.Instant;
import java.util.*;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface TrustReportRepository extends JpaRepository<TrustReportEntity, UUID> {
  Optional<TrustReportEntity> findByReporterMemberIdAndTargetTypeAndTargetId(
      UUID reporter, String type, UUID target);

  List<TrustReportEntity> findTop100ByStatusOrderByCreatedAtAscIdAsc(String status);

  @Query(
      "select r from TrustReportEntity r where r.status = 'OPEN' and (r.createdAt > :after"
          + " or (r.createdAt = :after and r.id > :afterId)) order by r.createdAt, r.id")
  List<TrustReportEntity> findOldestOpen(
      @Param("after") Instant after, @Param("afterId") UUID afterId, Limit limit);

  /** Reports settled before the time was recorded count as settled at {@code unknown}. */
  @Query(
      "select r from TrustReportEntity r where r.status = :status"
          + " and (coalesce(r.reviewedAt, :unknown) < :before"
          + " or (coalesce(r.reviewedAt, :unknown) = :before and r.id < :beforeId))"
          + " order by coalesce(r.reviewedAt, :unknown) desc, r.id desc")
  List<TrustReportEntity> findLastReviewed(
      @Param("status") String status,
      @Param("before") Instant before,
      @Param("beforeId") UUID beforeId,
      @Param("unknown") Instant unknown,
      Limit limit);

  List<TrustReportEntity> findByTargetTypeAndTargetIdAndStatus(
      String type, UUID target, String status);

  int countByTargetTypeAndTargetIdAndStatus(String type, UUID target, String status);
}
