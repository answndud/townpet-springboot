package com.townpet.discovery;

import com.townpet.common.CurrentMember;
import com.townpet.publication.api.PopularThresholds;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/popular-thresholds")
class AdminPopularThresholdController {
  private final PopularThresholds thresholds;

  AdminPopularThresholdController(PopularThresholds thresholds) {
    this.thresholds = thresholds;
  }

  @GetMapping
  Response list() {
    return new Response(thresholds.list());
  }

  @PatchMapping
  Response change(@Valid @RequestBody ChangeRequest request, @CurrentMember UUID moderator) {
    thresholds.change(request.minLikes(), moderator);
    return list();
  }

  /** The new number of likes by board code, for the boards that change. */
  record ChangeRequest(@NotEmpty Map<String, Integer> minLikes) {}

  record Response(List<PopularThresholds.Threshold> items) {}
}
