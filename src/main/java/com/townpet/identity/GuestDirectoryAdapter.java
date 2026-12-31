package com.townpet.identity;

import com.townpet.common.GuestSender;
import com.townpet.publication.api.GuestDirectory;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
class GuestDirectoryAdapter implements GuestDirectory {
  private final GuestStepUpService steps;

  GuestDirectoryAdapter(GuestStepUpService steps) {
    this.steps = steps;
  }

  @Override
  public GuestIdentity createAuthor(String password, GuestSender sender) {
    GuestAuthorEntity guest = steps.createGuest(password, sender);
    return new GuestIdentity(guest.getId(), guest.getPublicId());
  }

  @Override
  public GuestIdentity authenticate(UUID internalId, String password) {
    GuestAuthorEntity guest = steps.authenticateByInternalId(internalId, password);
    return new GuestIdentity(guest.getId(), guest.getPublicId());
  }
}
