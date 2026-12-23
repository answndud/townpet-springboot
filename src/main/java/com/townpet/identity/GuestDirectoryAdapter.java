package com.townpet.identity;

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
  public GuestIdentity authenticate(UUID publicId, String password) {
    GuestAuthorEntity guest = steps.authenticate(publicId, password);
    return new GuestIdentity(guest.getId(), guest.getPublicId());
  }

  @Override
  public GuestIdentity createCommentAuthor(String password) {
    GuestAuthorEntity guest = steps.createGuest(password);
    return new GuestIdentity(guest.getId(), guest.getPublicId());
  }

  @Override
  public GuestIdentity authenticateByInternalId(UUID internalId, String password) {
    GuestAuthorEntity guest = steps.authenticateByInternalId(internalId, password);
    return new GuestIdentity(guest.getId(), guest.getPublicId());
  }
}
