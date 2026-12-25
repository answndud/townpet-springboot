package com.townpet.discovery;

import java.sql.Timestamp;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

interface SearchEventRepository extends JpaRepository<SearchEventEntity, UUID> {
  Optional<SearchEventEntity> findByClientEventId(UUID clientEventId);

  /** Deletes at most {@code limit} of the oldest expired rows and commits, without loading them. */
  @Transactional
  @Modifying
  @Query(
      nativeQuery = true,
      value =
          "DELETE FROM search_event WHERE id IN (SELECT id FROM search_event"
              + " WHERE created_at < :cutoff ORDER BY created_at LIMIT :limit)")
  int deleteOldestBefore(@Param("cutoff") Timestamp cutoff, @Param("limit") int limit);
}
