package com.townpet.member;

import com.townpet.member.api.ExampleMembers;
import java.util.List;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
class ExampleMemberController {
  private final ExampleMembers examples;

  ExampleMemberController(ExampleMembers examples) {
    this.examples = examples;
  }

  /** Lets the screens mark example posts and hide their application forms. */
  @GetMapping("/api/v1/example-members")
  Response ids() {
    return new Response(examples.ids());
  }

  record Response(List<UUID> ids) {}
}
