package com.townpet.welfare;

import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/boards/adoption/posts")
class AdoptionLegacyController {
  private final AdoptionController adoptions;

  AdoptionLegacyController(AdoptionController adoptions) {
    this.adoptions = adoptions;
  }

  @GetMapping
  List<AdoptionController.Response> list(@RequestParam(defaultValue = "20") int limit) {
    return adoptions.list(Math.clamp(limit, 1, 50));
  }
}
