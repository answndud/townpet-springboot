package com.townpet.operations;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

public interface CorrectionRequestRepository extends JpaRepository<CorrectionRequestEntity, UUID> {
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  Optional<CorrectionRequestEntity> findLockedById(UUID id);

  List<CorrectionRequestEntity> findTop100ByMemberIdOrderByCreatedAtDescIdDesc(UUID memberId);

  List<CorrectionRequestEntity> findTop100ByOrderByCreatedAtDescIdDesc();
}
