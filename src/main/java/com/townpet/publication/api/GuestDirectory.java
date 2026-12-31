package com.townpet.publication.api;

import java.util.UUID;

public interface GuestDirectory {
  GuestIdentity createAuthor(String password);

  GuestIdentity authenticate(UUID internalId, String password);

  record GuestIdentity(UUID internalId, UUID publicId) {}
}
