package com.townpet.notification.api;

import com.townpet.common.UuidV7;
import java.util.UUID;
import org.springframework.lang.Nullable;

/**
 * @param targetPath the page the notification leads to; null for events stored before it existed
 */
public record NotificationEvent(
    UUID recipientMemberId,
    UUID eventId,
    @Nullable UUID actorMemberId,
    String type,
    String title,
    String body,
    @Nullable String targetPath) {
  /**
   * Tells a member what the operators decided, without saying which operator. It leads to the
   * operating rules, which also say how to object.
   */
  public static NotificationEvent fromOperators(
      UUID recipient, String title, String body) {
    return new NotificationEvent(
        recipient, UuidV7.randomUuid(), null, "MODERATION", title, body, "/rules");
  }

  /** For someone who had a plan with the author. The reason is between the author and the operators. */
  public static NotificationEvent planTakenDown(UUID member, String title) {
    return fromOperators(
        member,
        "참여한 글이 운영자에 의해 내려갔습니다",
        "\"" + title + "\" · 약속이 있었다면 진행하지 마세요.");
  }

  /** For someone who had a plan with an author who deleted the post, so there is no page to open. */
  public static NotificationEvent planDeleted(
      UUID member, UUID author, String type, String title) {
    return new NotificationEvent(
        member,
        UuidV7.randomUuid(),
        author,
        type,
        "신청하거나 참여한 글이 삭제되었습니다",
        "\"" + title + "\" · 글쓴이가 글을 지웠습니다. 약속이 있었다면 진행하지 마세요.",
        null);
  }

  /** For the author of a post or comment that the operators took down. */
  public static NotificationEvent takenDown(UUID author, String what, String title, String reason) {
    return fromOperators(
        author, what + " 숨겨졌습니다", "\"" + title + "\" · 사유: " + reason);
  }

  /** For the author of a post or comment that the operators erased while others could see it. */
  public static NotificationEvent erased(
      UUID author, String subject, String title, String reason) {
    return fromOperators(
        author, subject + " 운영자에 의해 삭제되었습니다", "\"" + title + "\" · 사유: " + reason);
  }

  /** For the author of a hidden post or comment that the operators made public again. */
  public static NotificationEvent shownAgain(UUID author, String what, String title) {
    return fromOperators(author, "숨겼던 " + what + " 다시 공개되었습니다", "\"" + title + "\"");
  }
}
