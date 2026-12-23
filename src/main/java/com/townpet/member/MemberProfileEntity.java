package com.townpet.member;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.DynamicUpdate;
import org.springframework.lang.Nullable;

// Writes only changed columns, so an overlapping update cannot make a private setting public again.
@DynamicUpdate
@Entity
@Table(name = "member_profile")
public class MemberProfileEntity {
  @Id private UUID memberId;

  @Nullable
  @Column(length = 500)
  private String bio;

  @Nullable
  @Column(name = "neighborhood_id")
  private UUID neighborhoodId;

  @Column(name = "show_public_posts", nullable = false)
  private boolean showPublicPosts = true;

  @Column(name = "show_public_comments", nullable = false)
  private boolean showPublicComments = true;

  @Column(name = "show_public_pets", nullable = false)
  private boolean showPublicPets = true;

  @Column(name = "show_public_reactions", nullable = false)
  private boolean showPublicReactions = true;

  @Column(nullable = false)
  private Instant updatedAt;

  protected MemberProfileEntity() {}

  public MemberProfileEntity(UUID memberId, @Nullable String bio, @Nullable UUID neighborhoodId, Instant now) {
    this.memberId = memberId;
    this.bio = bio;
    this.neighborhoodId = neighborhoodId;
    this.updatedAt = now;
  }

  public void update(@Nullable String bio, @Nullable UUID neighborhoodId, Instant now) {
    this.bio = bio;
    this.neighborhoodId = neighborhoodId;
    this.updatedAt = now;
  }

  public void updateVisibility(
      boolean showPublicPosts, boolean showPublicComments, boolean showPublicPets, Instant now) {
    updateVisibility(showPublicPosts, showPublicComments, showPublicPets, true, now);
  }

  public void updateVisibility(
      boolean showPublicPosts,
      boolean showPublicComments,
      boolean showPublicPets,
      boolean showPublicReactions,
      Instant now) {
    this.showPublicPosts = showPublicPosts;
    this.showPublicComments = showPublicComments;
    this.showPublicPets = showPublicPets;
    this.showPublicReactions = showPublicReactions;
    this.updatedAt = now;
  }

  public UUID getMemberId() {
    return memberId;
  }

  public @Nullable String getBio() {
    return bio;
  }

  public @Nullable UUID getNeighborhoodId() {
    return neighborhoodId;
  }

  public boolean isShowPublicPosts() {
    return showPublicPosts;
  }

  public boolean isShowPublicComments() {
    return showPublicComments;
  }

  public boolean isShowPublicPets() {
    return showPublicPets;
  }

  public boolean isShowPublicReactions() {
    return showPublicReactions;
  }
}
