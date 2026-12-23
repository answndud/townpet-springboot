package com.townpet.identity;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

interface GuestAuthorRepository extends JpaRepository<GuestAuthorEntity, UUID> {
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  Optional<GuestAuthorEntity> findLockedByPublicId(UUID publicId);
}
