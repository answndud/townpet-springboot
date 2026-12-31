package com.townpet.member;

import com.townpet.common.CurrentMember;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/guest-blocks")
class GuestBlockController {
  private final GuestBlocks blocks;

  GuestBlockController(GuestBlocks blocks) {
    this.blocks = blocks;
  }

  @GetMapping
  List<GuestBlocks.Block> list() {
    return blocks.list();
  }

  @PostMapping
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void block(@Valid @RequestBody Request request, @CurrentMember UUID moderator) {
    blocks.block(request.kind(), request.contentId(), moderator);
  }

  @DeleteMapping("/{id}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void unblock(@PathVariable UUID id, @CurrentMember UUID moderator) {
    blocks.unblock(id, moderator);
  }

  record Request(@NotNull GuestBlocks.Kind kind, @NotNull UUID contentId) {}
}
