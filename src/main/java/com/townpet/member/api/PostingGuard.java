package com.townpet.member.api;

import com.townpet.common.DomainProblemException;
import com.townpet.common.GuestSender;
import com.townpet.common.RequestRateLimiter;
import com.townpet.member.GuestBlocks;
import com.townpet.member.MemberRepository;
import com.townpet.member.PostingRules;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/**
 * Stops floods and advertising. Every endpoint that saves text other people read calls it first.
 * The text is checked before the attempt is counted, so a refused text costs the writer nothing.
 */
@Component
public class PostingGuard {
  private static final Pattern LINK =
      Pattern.compile("https?://(?:www\\.)?|www\\.", Pattern.CASE_INSENSITIVE);
  private static final int MAX_LINKS = 1;
  private static final Duration NEW_MEMBER = Duration.ofDays(7);
  private static final Duration HOUR = Duration.ofHours(1);

  private final PostingRules rules;
  private final GuestBlocks blocks;
  private final MemberRepository members;
  private final RequestRateLimiter limiter;
  private final Clock clock;

  PostingGuard(
      PostingRules rules,
      GuestBlocks blocks,
      MemberRepository members,
      RequestRateLimiter limiter,
      Clock clock) {
    this.blocks = blocks;
    this.rules = rules;
    this.members = members;
    this.limiter = limiter;
    this.clock = clock;
  }

  public void post(UUID memberId, @Nullable String... texts) {
    edit(memberId, texts);
    limiter.requireCapacity("member-post", memberId.toString(), 10, HOUR);
  }

  public void comment(UUID memberId, @Nullable String... texts) {
    edit(memberId, texts);
    limiter.requireCapacity("member-comment", memberId.toString(), 60, HOUR);
  }

  /** Applications, sightings and joining: anything sent to the author of a post. */
  public void respond(UUID memberId, @Nullable String... texts) {
    edit(memberId, texts);
    limiter.requireCapacity("member-response", memberId.toString(), 30, HOUR);
  }

  /** Changing a text that is already up: checked the same way but not counted. */
  public void edit(UUID memberId, @Nullable String... texts) {
    requireMemberWriting();
    close(memberId, texts);
  }

  /** The last words of a post. Ending one is allowed while writing is off. */
  public void close(UUID memberId, @Nullable String... texts) {
    boolean established =
        members
            .findById(memberId)
            .filter(member -> member.getCreatedAt().isBefore(Instant.now(clock).minus(NEW_MEMBER)))
            .isPresent();
    checkText(!established, texts);
  }

  /** Changing the time or place of a plan tells everyone who joined, so it is counted. */
  public void changePlan(UUID memberId, @Nullable String... texts) {
    edit(memberId, texts);
    limiter.requireCapacity("member-plan-change", memberId.toString(), 10, HOUR);
  }

  public void guestPost(GuestSender sender, @Nullable String... texts) {
    if (!rules.switches().posts()) throw new GuestWritingOffException();
    if (blocks.isBlocked(sender)) throw new GuestBlockedException();
    checkText(true, texts);
  }

  public void guestComment(GuestSender sender, @Nullable String... texts) {
    if (!rules.switches().comments()) throw new GuestWritingOffException();
    if (blocks.isBlocked(sender)) throw new GuestBlockedException();
    checkText(true, texts);
  }

  /** For what members make public without a text to check, such as photos. */
  public void requireMemberWriting() {
    if (!rules.switches().memberWriting()) throw new MemberWritingOffException();
  }

  public void requireSignUp() {
    if (!rules.switches().signUp()) throw new SignUpOffException();
  }

  /** For a text with rules of its own, such as a nickname. */
  public boolean hasBannedWord(String text) {
    return rules.hasBannedWord(text);
  }

  private void checkText(boolean limitLinks, @Nullable String... texts) {
    long links = 0;
    for (String text : texts) {
      if (text == null || text.isBlank()) continue;
      if (rules.hasBannedWord(text)) throw new BannedWordException();
      links += LINK.matcher(text).results().count();
    }
    if (limitLinks && links > MAX_LINKS) throw new TooManyLinksException();
  }

  static final class BannedWordException extends DomainProblemException {
    BannedWordException() {
      super(HttpStatus.BAD_REQUEST, "BANNED_WORD");
    }
  }

  static final class TooManyLinksException extends DomainProblemException {
    TooManyLinksException() {
      super(HttpStatus.BAD_REQUEST, "TOO_MANY_LINKS");
    }
  }

  static final class MemberWritingOffException extends DomainProblemException {
    MemberWritingOffException() {
      super(HttpStatus.FORBIDDEN, "MEMBER_WRITING_OFF");
    }
  }

  static final class SignUpOffException extends DomainProblemException {
    SignUpOffException() {
      super(HttpStatus.FORBIDDEN, "SIGN_UP_OFF");
    }
  }

  static final class GuestWritingOffException extends DomainProblemException {
    GuestWritingOffException() {
      super(HttpStatus.FORBIDDEN, "GUEST_WRITING_OFF");
    }
  }

  static final class GuestBlockedException extends DomainProblemException {
    GuestBlockedException() {
      super(HttpStatus.FORBIDDEN, "GUEST_BLOCKED");
    }
  }
}
