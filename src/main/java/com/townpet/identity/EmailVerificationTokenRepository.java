package com.townpet.identity;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface EmailVerificationTokenRepository
    extends JpaRepository<EmailVerificationTokenEntity, UUID> {
  Optional<EmailVerificationTokenEntity> findByTokenHashAndExpiresAtAfter(
      String tokenHash, Instant now);

  long countByMemberIdAndCreatedAtAfter(UUID memberId, Instant createdAt);

  void deleteAllByMemberId(UUID memberId);

  /** Expires tokens instead of deleting them, so they still count toward the hourly limit. */
  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query(
      "update EmailVerificationTokenEntity token set token.expiresAt = :now"
          + " where token.memberId = :memberId and token.expiresAt > :now")
  void expireAllByMemberId(UUID memberId, Instant now);
}
