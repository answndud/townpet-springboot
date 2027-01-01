package com.townpet.engagement.api;

import com.townpet.common.DomainProblemException;
import com.townpet.common.UuidV7;
import com.townpet.member.api.MemberDirectory;
import com.townpet.notification.api.NotificationEvent;
import com.townpet.relationship.api.BlockDirectory;
import com.townpet.relationship.api.ContactAgreement.Kind;
import com.townpet.relationship.api.ContactAgreement.Parties;
import java.util.List;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The member whom the author of a post picked from its comments to share a contact note with. */
@Service
public class ContactPartners {
  private final List<ContactPost> posts;
  private final CommentAuthors commenters;
  private final MemberDirectory members;
  private final BlockDirectory blocks;
  private final ApplicationEventPublisher events;

  ContactPartners(
      List<ContactPost> posts,
      CommentAuthors commenters,
      MemberDirectory members,
      BlockDirectory blocks,
      ApplicationEventPublisher events) {
    this.posts = posts;
    this.commenters = commenters;
    this.members = members;
    this.blocks = blocks;
    this.events = events;
  }

  /** For the author of an open post only; anyone else gets the answer of a missing post. */
  @Transactional
  public List<UUID> candidates(UUID owner, Kind kind, UUID id) {
    if (!post(kind).isOpenPostOf(owner, id)) throw new ContactPostNotFoundException();
    return commenters.membersOn(kind.name(), id).stream()
        .filter(member -> !member.equals(owner))
        .filter(members::exists)
        .filter(member -> !blocks.isBlocked(owner, member))
        .toList();
  }

  @Transactional
  public void choose(UUID owner, Kind kind, UUID id, UUID member) {
    if (!candidates(owner, kind, id).contains(member)) throw new ContactPartnerException();
    ContactPost post = post(kind);
    UUID earlier = post.find(id).map(Parties::partnerId).orElse(null);
    if (member.equals(earlier)) return;
    if (earlier != null) end(owner, kind, id);
    post.set(id, member);
    post.find(id)
        .ifPresent(
            parties ->
                tell(member, owner, kind, parties, "연락할 회원으로 정해졌습니다", "에서 연락 메모를 함께 쓸 수 있습니다."));
  }

  /** Either of the two ends it, and the other one is told. */
  @Transactional
  public void leave(UUID member, Kind kind, UUID id) {
    Parties parties = post(kind).find(id).orElseThrow(ContactPostNotFoundException::new);
    if (!member.equals(parties.ownerId()) && !member.equals(parties.partnerId())) {
      throw new ContactPostNotFoundException();
    }
    end(member, kind, id);
  }

  /** To be called before the post is closed. Does nothing when nobody was picked. */
  @Transactional
  public void end(UUID actor, Kind kind, UUID id) {
    ContactPost post = post(kind);
    Parties parties = post.find(id).orElse(null);
    if (parties == null) return;
    post.set(id, null);
    UUID other = actor.equals(parties.ownerId()) ? parties.partnerId() : parties.ownerId();
    tell(other, actor, kind, parties, "연락 메모가 닫혔습니다", "에서 함께 쓰던 연락 메모는 더 볼 수 없습니다.");
  }

  /** A member who left is nobody's contact any more. */
  public void forget(UUID member) {
    posts.forEach(post -> post.forget(member));
  }

  private ContactPost post(Kind kind) {
    return posts.stream()
        .filter(post -> post.kind() == kind)
        .findFirst()
        .orElseThrow(ContactPostNotFoundException::new);
  }

  private void tell(
      UUID member, UUID actor, Kind kind, Parties parties, String title, String body) {
    events.publishEvent(
        new NotificationEvent(
            member,
            UuidV7.randomUuid(),
            actor,
            kind.name(),
            title,
            "\"" + parties.title() + "\" 글" + body,
            parties.path()));
  }
}

final class ContactPostNotFoundException extends DomainProblemException {
  ContactPostNotFoundException() {
    super(HttpStatus.NOT_FOUND, "CONTACT_POST_NOT_FOUND");
  }
}

final class ContactPartnerException extends DomainProblemException {
  ContactPartnerException() {
    super(HttpStatus.BAD_REQUEST, "CONTACT_PARTNER");
  }
}
