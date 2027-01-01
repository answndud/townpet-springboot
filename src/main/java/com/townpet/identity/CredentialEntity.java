package com.townpet.identity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.DynamicUpdate;
import org.springframework.lang.Nullable;

// Writes only changed columns, so a concurrent password or email update cannot undo a sanction.
@DynamicUpdate
@Entity
@Table(name = "identity_credential")
public class CredentialEntity {
  @Id private UUID id;

  @Column(name = "member_id", nullable = false)
  private UUID memberId;

  @Column(nullable = false, unique = true, length = 320, columnDefinition = "citext")
  private String email;

  @Column(name = "password_hash", nullable = false, length = 100)
  private String passwordHash;

  @Column(nullable = false)
  private boolean enabled = true;

  @Column(nullable = false, length = 30)
  private String role = "MEMBER";

  @Column(nullable = false)
  private boolean lifecycleLocked;

  @Nullable private Instant emailVerifiedAt;

  /** Set only while {@code enabled} is false; null means that there is no end. */
  @Nullable private Instant suspendedUntil;

  @Nullable
  @Column(length = 500)
  private String suspensionReason;

  /** Of the cookie in the browser of the last sign-up; null once the email is verified. */
  @Nullable
  @Column(length = 64)
  private String signUpBrowserHash;

  protected CredentialEntity() {}

  public CredentialEntity(UUID memberId, String email, String passwordHash) {
    this(memberId, email, passwordHash, "MEMBER");
  }

  public CredentialEntity(UUID memberId, String email, String passwordHash, String role) {
    this(memberId, email, passwordHash, role, false);
  }

  public CredentialEntity(
      UUID memberId, String email, String passwordHash, String role, boolean lifecycleLocked) {
    this.id = UUID.randomUUID();
    this.memberId = memberId;
    this.email = email;
    this.passwordHash = passwordHash;
    this.role = role;
    this.lifecycleLocked = lifecycleLocked;
  }

  public UUID getMemberId() {
    return memberId;
  }

  public String getEmail() {
    return email;
  }

  public String getPasswordHash() {
    return passwordHash;
  }

  /** A suspension with an end is over at that time without anyone lifting it. */
  public boolean isSuspended(Instant now) {
    return !enabled && (suspendedUntil == null || suspendedUntil.isAfter(now));
  }

  void suspend(@Nullable Instant until, String reason) {
    enabled = false;
    suspendedUntil = until;
    suspensionReason = reason;
  }

  void liftSuspension() {
    enabled = true;
    suspendedUntil = null;
    suspensionReason = null;
  }

  @Nullable
  Instant getSuspendedUntil() {
    return suspendedUntil;
  }

  @Nullable
  String getSuspensionReason() {
    return suspensionReason;
  }

  public String getRole() {
    return role;
  }

  public boolean isLifecycleLocked() {
    return lifecycleLocked;
  }

  public void changePassword(String passwordHash) {
    if (lifecycleLocked) {
      throw new IllegalStateException("Credential lifecycle is locked");
    }
    this.passwordHash = passwordHash;
  }

  /** The lock is against changes by email; the caller has checked both factors of a moderator. */
  void changeModeratorPassword(String passwordHash) {
    if (!"MODERATOR".equals(role)) throw new IllegalStateException("Not a moderator");
    this.passwordHash = passwordHash;
  }

  public boolean isEmailVerified() {
    return emailVerifiedAt != null;
  }

  public void verifyEmail(Instant verifiedAt) {
    if (lifecycleLocked) {
      throw new IllegalStateException("Credential lifecycle is locked");
    }
    this.emailVerifiedAt = verifiedAt;
    this.signUpBrowserHash = null;
  }

  void signedUpIn(String browserHash) {
    this.signUpBrowserHash = browserHash;
  }

  @Nullable
  String getSignUpBrowserHash() {
    return signUpBrowserHash;
  }
}
