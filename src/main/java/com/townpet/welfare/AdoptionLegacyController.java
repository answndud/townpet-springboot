package com.townpet.welfare;

import com.townpet.common.CurrentMember;
import java.util.List;
import java.util.UUID;
import org.springframework.lang.Nullable;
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
  List<AdoptionController.Response> list(
      @RequestParam(defaultValue = "20") int limit,
      @CurrentMember(required = false) @Nullable UUID viewer) {
    return adoptions.list(null, Math.clamp(limit, 1, 50), viewer).items();
  }
}
