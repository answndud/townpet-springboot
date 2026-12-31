package com.townpet.welfare;

import com.townpet.common.PublicSeoProvider;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
class HospitalReviewSeoProvider implements PublicSeoProvider {
  private final HospitalReviewService reviews;

  HospitalReviewSeoProvider(HospitalReviewService reviews) {
    this.reviews = reviews;
  }

  @Override
  public String route() {
    return "hospital-reviews";
  }

  @Override
  public Optional<SeoPage> find(UUID id) {
    return reviews
        .find(id)
        .map(
            review ->
                new SeoPage(
                    review.hospitalName() + " 후기",
                    review.body(),
                    review.body(),
                    review.createdAt(),
                    review.updatedAt()));
  }
}
