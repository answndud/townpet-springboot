package com.townpet.catalog;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface NeighborhoodRepository extends JpaRepository<NeighborhoodEntity, UUID> {
  Optional<NeighborhoodEntity> findBySlug(String slug);
}
