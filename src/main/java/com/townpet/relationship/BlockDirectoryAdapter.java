package com.townpet.relationship;

import com.townpet.relationship.api.BlockDirectory;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
class BlockDirectoryAdapter implements BlockDirectory {
  private final BlockRepository blocks;

  BlockDirectoryAdapter(BlockRepository blocks) {
    this.blocks = blocks;
  }

  @Override
  @Transactional(readOnly = true)
  public boolean isBlocked(UUID memberId, UUID otherMemberId) {
    return blocks.existsBetween(memberId, otherMemberId);
  }

  @Override
  @Transactional(readOnly = true)
  public Set<UUID> blockedMemberIds(UUID memberId) {
    return Set.copyOf(blocks.findMemberIdsBlockedEitherWay(memberId));
  }
}
