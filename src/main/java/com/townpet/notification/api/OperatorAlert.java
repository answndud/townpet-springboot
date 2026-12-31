package com.townpet.notification.api;

import com.townpet.common.UuidV7;
import java.util.UUID;

/**
 * Tells every operator that something waits for them. An operator can read it before the second
 * sign-in step, so it must not repeat what a visitor wrote.
 */
public record OperatorAlert(
    UUID eventId, String type, String title, String body, String targetPath) {
  public OperatorAlert(String type, String title, String body, String targetPath) {
    this(UuidV7.randomUuid(), type, title, body, targetPath);
  }
}
