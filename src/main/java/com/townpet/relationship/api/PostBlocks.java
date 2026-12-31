package com.townpet.relationship.api;

import com.townpet.common.ModeratedContent;
import java.util.List;
import java.util.UUID;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Applies blocks to the page of a listing, gathering and so on, as its list already does. */
@Component
public class PostBlocks {
  private final BlockDirectory blocks;
  private final List<ModeratedContent> contents;

  PostBlocks(BlockDirectory blocks, List<ModeratedContent> contents) {
    this.blocks = blocks;
    this.contents = contents;
  }

  /**
   * True when the page must answer as if the post did not exist. A member with a plan that depends
   * on the post still sees it, because that page is where the plan is called off.
   *
   * @param kind the {@link ModeratedContent#kind()}
   */
  @Transactional(readOnly = true)
  public boolean hides(String kind, UUID id, @Nullable UUID viewer) {
    if (viewer == null) return false;
    return contents.stream()
        .filter(content -> content.kind().equals(kind))
        .findFirst()
        .filter(
            content ->
                content
                    .find(id)
                    .filter(post -> blocks.isBlocked(viewer, post.authorMemberId()))
                    .isPresent())
        .filter(content -> !content.involvedMembers(id).contains(viewer))
        .isPresent();
  }
}
