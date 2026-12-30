package com.townpet.member;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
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
  PostingRules.Guests guests() {
    return rules.guests();
  }

  @GetMapping("/api/admin/posting-rules")
  Response rules() {
    return new Response(rules.guests(), rules.words());
  }

  @PutMapping("/api/admin/posting-rules/guests")
  Response setGuests(@Valid @RequestBody GuestsRequest request) {
    rules.setGuests(request.posts(), request.comments());
    return rules();
  }

  @PostMapping("/api/admin/posting-rules/words")
  Response addWord(@Valid @RequestBody WordRequest request) {
    String word = PostingRules.normalize(request.word());
    if (word.length() < 2) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Word is too short");
    }
    rules.addWord(word);
    return rules();
  }

  @DeleteMapping("/api/admin/posting-rules/words")
  Response removeWord(@RequestParam String word) {
    rules.removeWord(word);
    return rules();
  }

  record GuestsRequest(@NotNull Boolean posts, @NotNull Boolean comments) {}

  record WordRequest(@NotBlank @Size(max = 40) String word) {}

  record Response(PostingRules.Guests guests, List<String> words) {}
}
