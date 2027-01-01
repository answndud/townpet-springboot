package com.townpet.identity;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.OptionalLong;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
class MfaService {
  static final String SESSION_VERIFIED_ATTRIBUTE = "TOWNPET_MFA_VERIFIED";
  private static final Duration ENROLLMENT_LIFETIME = Duration.ofMinutes(10);
  private static final int RECOVERY_CODE_COUNT = 8;
  private final MfaFactorRepository factors;
  private final MfaRecoveryCodeRepository recoveryCodes;
  private final PasswordEncoder passwordEncoder;
  private final AccountTokenCipher cipher;
  private final TotpService totp;
  private final Clock clock;
  private final AuthAuditRepository audit;
  private final ModeratorAlerts alerts;

  MfaService(
      MfaFactorRepository factors,
      MfaRecoveryCodeRepository recoveryCodes,
      PasswordEncoder passwordEncoder,
      AccountTokenCipher cipher,
      TotpService totp,
      AuthAuditRepository audit,
      ModeratorAlerts alerts,
      Clock clock) {
    this.alerts = alerts;
    this.factors = factors;
    this.recoveryCodes = recoveryCodes;
    this.passwordEncoder = passwordEncoder;
    this.cipher = cipher;
    this.totp = totp;
    this.audit = audit;
    this.clock = clock;
  }

  @Transactional
  Enrollment startEnrollment(UUID memberId) {
    MfaFactorEntity factor = factors.findLockedByMemberId(memberId).orElse(null);
    if (factor != null && factor.getEnabledAt() != null) {
      throw new ResponseStatusException(HttpStatus.CONFLICT, "MFA is already enabled");
    }
    String secret = totp.newSecret();
    Instant now = Instant.now(clock);
    if (factor == null) {
      factors.save(
          new MfaFactorEntity(memberId, cipher.encrypt(secret), now.plus(ENROLLMENT_LIFETIME), Instant.now(clock)));
    } else {
      factor.replaceEnrollment(cipher.encrypt(secret), now.plus(ENROLLMENT_LIFETIME), now);
      factors.save(factor);
    }
    audit.save(new AuthAuditEntity(memberId, "MFA_ENROLLMENT_STARTED", Instant.now(clock)));
    return new Enrollment(secret, totp.otpauthUri(secret, memberId), now.plus(ENROLLMENT_LIFETIME));
  }

  @Transactional
  List<String> confirmEnrollment(UUID memberId, String code) {
    MfaFactorEntity factor =
        factors
            .findLockedByMemberId(memberId)
            .orElseThrow(
                () ->
                    new ResponseStatusException(
                        HttpStatus.BAD_REQUEST, "MFA enrollment is required"));
    Instant now = Instant.now(clock);
    if (factor.getEnabledAt() != null) {
      throw new ResponseStatusException(HttpStatus.CONFLICT, "MFA is already enabled");
    }
    if (factor.getEnrollmentExpiresAt().isBefore(now)
        || !acceptCode(factor, code, now)) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid or expired MFA code");
    }
    factor.enable(now);
    recoveryCodes.deleteByMemberId(memberId);
    List<String> rawCodes = new ArrayList<>();
    for (int index = 0; index < RECOVERY_CODE_COUNT; index++) {
      String rawCode = recoveryCode();
      rawCodes.add(rawCode);
      recoveryCodes.save(new MfaRecoveryCodeEntity(memberId, passwordEncoder.encode(rawCode), Instant.now(clock)));
    }
    audit.save(new AuthAuditEntity(memberId, "MFA_ENROLLED", Instant.now(clock)));
    alerts.send(memberId, "운영자 계정에 인증 앱을 등록했습니다");
    return rawCodes;
  }

  @Transactional(readOnly = true)
  boolean isEnabled(UUID memberId) {
    return factors.findById(memberId).map(factor -> factor.getEnabledAt() != null).orElse(false);
  }

  @Transactional
  void verify(UUID memberId, String code) {
    MfaFactorEntity factor =
        factors
            .findLockedByMemberId(memberId)
            .filter(item -> item.getEnabledAt() != null)
            .orElseThrow(
                () ->
                    new ResponseStatusException(
                        HttpStatus.FORBIDDEN, "MFA enrollment is required"));
    if (!acceptCode(factor, code, Instant.now(clock))) {
      throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid MFA code");
    }
    audit.save(new AuthAuditEntity(memberId, "MFA_VERIFIED", Instant.now(clock)));
  }

  @Transactional
  void useRecoveryCode(UUID memberId, String rawCode) {
    if (factors.findById(memberId).filter(item -> item.getEnabledAt() != null).isEmpty()) {
      throw new ResponseStatusException(HttpStatus.FORBIDDEN, "MFA enrollment is required");
    }
    List<MfaRecoveryCodeEntity> codes = recoveryCodes.findByMemberIdAndUsedAtIsNull(memberId);
    for (MfaRecoveryCodeEntity code : codes) {
      if (passwordEncoder.matches(rawCode, code.getCodeHash())) {
        code.markUsed(Instant.now(clock));
        recoveryCodes.save(code);
        audit.save(new AuthAuditEntity(memberId, "MFA_RECOVERY_USED", Instant.now(clock)));
        alerts.send(memberId, "운영자 계정에서 복구 코드를 썼습니다");
        return;
      }
    }
    throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid MFA recovery code");
  }

  /** The caller holds the row lock, so two requests cannot both use the same code. */
  private boolean acceptCode(MfaFactorEntity factor, String code, Instant now) {
    OptionalLong step = totp.matchingStep(cipher.decrypt(factor.getSecretCiphertext()), code, now);
    return step.isPresent() && factor.useStep(step.getAsLong(), now);
  }

  private static String recoveryCode() {
    return UUID.randomUUID()
        .toString()
        .replace("-", "")
        .substring(0, 16)
        .toUpperCase(java.util.Locale.ROOT);
  }

  record Enrollment(String secret, String otpauthUri, Instant expiresAt) {}
}
