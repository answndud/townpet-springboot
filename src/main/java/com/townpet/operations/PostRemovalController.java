package com.townpet.operations;

import com.townpet.common.CurrentMember;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/moderation/removals")
@PreAuthorize("hasRole('MODERATOR')")
class PostRemovalController {
  private final PostRemoval removal;

  PostRemovalController(PostRemoval removal) {
    this.removal = removal;
  }

  @PostMapping
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void remove(@CurrentMember UUID moderator, @Valid @RequestBody RemovalRequest request) {
    removal.remove(moderator, request.kind(), request.id(), request.reason());
  }

  record RemovalRequest(
      @NotBlank @Size(max = 30) String kind,
      @NotNull UUID id,
      @NotBlank @Size(max = 500) String reason) {}
}
