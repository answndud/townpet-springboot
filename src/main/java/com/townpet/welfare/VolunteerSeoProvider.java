package com.townpet.welfare;

import com.townpet.common.PublicSeoProvider;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
class VolunteerSeoProvider implements PublicSeoProvider {
  private final VolunteerService volunteer;

  VolunteerSeoProvider(VolunteerService volunteer) {
    this.volunteer = volunteer;
  }

  @Override
  public String route() {
    return "volunteer";
  }

  @Override
  public Optional<SeoPage> find(UUID id) {
    return volunteer
        .find(id)
        .filter(item -> !item.status().equals("CLOSED"))
        .map(
            item ->
                new SeoPage(
                    item.title(),
                    item.description(),
                    item.description(),
                    item.createdAt(),
                    item.updatedAt()));
  }
}
