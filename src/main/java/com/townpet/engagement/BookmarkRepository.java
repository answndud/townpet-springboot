package com.townpet.engagement;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface BookmarkRepository extends JpaRepository<BookmarkEntity, UUID> {
  Optional<BookmarkEntity> findByPublicationIdAndMemberId(UUID publicationId, UUID memberId);

  @Query(
      "select b from BookmarkEntity b where b.memberId = :memberId"
          + " and (b.createdAt < :createdAt or (b.createdAt = :createdAt and b.id < :id))"
          + " order by b.createdAt desc, b.id desc")
  List<BookmarkEntity> findPageBefore(
      @Param("memberId") UUID memberId,
      @Param("createdAt") Instant createdAt,
      @Param("id") UUID id,
      Limit limit);

  List<BookmarkEntity> findTop100ByMemberIdOrderByCreatedAtDescIdDesc(UUID memberId);
}
