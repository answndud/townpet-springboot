package com.townpet.member;

import com.townpet.common.CurrentMember;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
class PostingRuleController {
  private final PostingRules rules;

  PostingRuleController(PostingRules rules) {
    this.rules = rules;
  }

  @GetMapping("/api/v1/posting-rules")
  PostingRules.Switches switches() {
    return rules.switches();
  }

  @GetMapping("/api/admin/posting-rules")
  Response rules() {
    return new Response(rules.switches(), rules.words());
  }

  @PutMapping("/api/admin/posting-rules/switches/{which}")
  Response turn(
      @PathVariable PostingRules.Switch which,
      @Valid @RequestBody SwitchRequest request,
      @CurrentMember UUID moderator) {
    rules.turn(which, request.on(), moderator);
    return rules();
  }

  @PostMapping("/api/admin/posting-rules/words")
  Response addWord(@Valid @RequestBody WordRequest request, @CurrentMember UUID moderator) {
    String word = PostingRules.normalize(request.word());
    if (word.length() < 2) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Word is too short");
    }
    rules.addWord(word, moderator);
    return rules();
  }

  @DeleteMapping("/api/admin/posting-rules/words")
  Response removeWord(@RequestParam String word, @CurrentMember UUID moderator) {
    rules.removeWord(word, moderator);
    return rules();
  }

  record SwitchRequest(@NotNull Boolean on) {}

  record WordRequest(@NotBlank @Size(max = 40) String word) {}

  record Response(PostingRules.Switches switches, List<String> words) {}
}
