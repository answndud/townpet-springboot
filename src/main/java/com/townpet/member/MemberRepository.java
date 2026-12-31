package com.townpet.member;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

public interface MemberRepository extends JpaRepository<MemberEntity, UUID> {
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  Optional<MemberEntity> findLockedById(UUID id);

  List<MemberEntity> findTop200ByNicknameContainingIgnoreCaseOrderByCreatedAtDesc(String text);

  boolean existsByIdAndDeletedAtIsNull(UUID id);
}
