package com.townpet.publication.api;

import com.townpet.common.GuestSender;
import java.util.UUID;

public interface GuestDirectory {
  GuestIdentity createAuthor(String password, GuestSender sender);

  GuestIdentity authenticate(UUID internalId, String password);

  record GuestIdentity(UUID internalId, UUID publicId) {}
}
