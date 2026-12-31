package com.townpet.relationship;

import com.townpet.common.DomainProblemException;
import com.townpet.common.UuidV7;
import com.townpet.member.api.MemberDirectory;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class RelationshipService {
  private final FollowRepository follows;
  private final BlockRepository blocks;
  private final MemberDirectory members;
  private final RelationshipMutationLock mutationLock;

  RelationshipService(
      FollowRepository follows,
      BlockRepository blocks,
      MemberDirectory members,
      RelationshipMutationLock mutationLock) {
    this.follows = follows;
    this.blocks = blocks;
    this.members = members;
    this.mutationLock = mutationLock;
  }

  @Transactional(readOnly = true)
  RelationshipState state(UUID viewerId, UUID targetId) {
    requireTarget(targetId);
    return new RelationshipState(
        follows.findByFollowerMemberIdAndFollowedMemberId(viewerId, targetId).isPresent(),
        blocks.findByBlockerMemberIdAndBlockedMemberId(viewerId, targetId).isPresent());
  }

  @Transactional
  RelationshipState set(UUID viewerId, UUID targetId, boolean followActive, boolean blockActive) {
    // Undoing also works for a member who has deleted the account.
    if (followActive || blockActive) requireTarget(targetId);
    if (viewerId.equals(targetId)) throw new RelationshipSelfTargetException();
    mutationLock.acquire(viewerId, targetId);
    var follow = follows.findByFollowerMemberIdAndFollowedMemberId(viewerId, targetId);
    var block = blocks.findByBlockerMemberIdAndBlockedMemberId(viewerId, targetId);
    if (blockActive) {
      follow.ifPresent(follows::delete);
      blocks.insertIfAbsent(UuidV7.randomUuid(), viewerId, targetId);
    } else {
      block.ifPresent(blocks::delete);
      if (followActive) follows.insertIfAbsent(UuidV7.randomUuid(), viewerId, targetId);
      if (!followActive) follow.ifPresent(follows::delete);
    }
    return new RelationshipState(followActive && !blockActive, blockActive);
  }

  private void requireTarget(UUID targetId) {
    if (!members.exists(targetId))
      throw new RelationshipTargetNotFoundException();
  }

  record RelationshipState(boolean following, boolean blocking) {}
}

final class RelationshipTargetNotFoundException extends DomainProblemException {
  RelationshipTargetNotFoundException() {
    super(HttpStatus.NOT_FOUND, "RELATIONSHIP_TARGET_NOT_FOUND");
  }
}

final class RelationshipSelfTargetException extends DomainProblemException {
  RelationshipSelfTargetException() {
    super(HttpStatus.BAD_REQUEST, "RELATIONSHIP_SELF_TARGET");
  }
}
