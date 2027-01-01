package com.townpet.identity;

import java.time.Instant;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AuthAuditRepository extends JpaRepository<AuthAuditEntity, UUID> {
  /** Counts from the last password reset, so that a reset lets the moderator in again. */
  @Query(
      "select count(audit) from AuthAuditEntity audit where audit.memberId = :memberId"
          + " and audit.action in ('MFA_FAILED', 'MFA_RECOVERY_FAILED') and audit.createdAt > :since"
          + " and not exists (select 1 from AuthAuditEntity reset where reset.memberId = :memberId"
          + " and reset.action = 'PASSWORD_RESET' and reset.createdAt >= audit.createdAt)")
  long countSecondFactorFailures(@Param("memberId") UUID memberId, @Param("since") Instant since);
}
