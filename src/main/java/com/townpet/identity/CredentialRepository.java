package com.townpet.identity;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface CredentialRepository extends JpaRepository<CredentialEntity, UUID> {
  Optional<CredentialEntity> findByEmailIgnoreCase(String email);

  Optional<CredentialEntity> findByMemberId(UUID memberId);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select credential from CredentialEntity credential where credential.memberId = :memberId")
  Optional<CredentialEntity> findLockedByMemberId(UUID memberId);

  /**
   * Replaces the password of an account whose email was never verified. The condition is part of
   * the update, so an account that is verified at the same moment keeps its password.
   */
  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query(
      "update CredentialEntity credential set credential.passwordHash = :passwordHash,"
          + " credential.signUpBrowserHash = :browserHash"
          + " where credential.memberId = :memberId and credential.emailVerifiedAt is null"
          + " and credential.enabled = true and credential.lifecycleLocked = false")
  int replaceUnverifiedPassword(UUID memberId, String passwordHash, String browserHash);
}
