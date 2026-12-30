package com.townpet.identity;

import java.util.UUID;
import org.springframework.lang.Nullable;
import org.springframework.session.jdbc.JdbcIndexedSessionRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Service
class SessionRevocationService {
  private final JdbcIndexedSessionRepository sessions;

  SessionRevocationService(JdbcIndexedSessionRepository sessions) {
    this.sessions = sessions;
  }

  void revokeAll(UUID memberId) {
    revokeOthers(memberId, null);
  }

  private void revokeOthers(UUID memberId, @Nullable String keptSessionId) {
    sessions.findByPrincipalName(memberId.toString()).keySet().stream()
        .filter(id -> !id.equals(keptSessionId))
        .forEach(sessions::deleteById);
  }

  /**
   * Revokes sessions once the current transaction has committed, so a login that still read the old
   * credential state either has its session deleted here or sees the new state when it rechecks.
   */
  void revokeAllAfterCommit(UUID memberId) {
    revokeOthersAfterCommit(memberId, null);
  }

  /** As {@link #revokeAllAfterCommit}, but the device with this session stays signed in. */
  void revokeOthersAfterCommit(UUID memberId, @Nullable String keptSessionId) {
    TransactionSynchronizationManager.registerSynchronization(
        new TransactionSynchronization() {
          @Override
          public void afterCommit() {
            revokeOthers(memberId, keptSessionId);
          }
        });
  }
}
