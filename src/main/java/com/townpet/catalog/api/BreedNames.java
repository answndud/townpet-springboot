package com.townpet.catalog.api;

import java.util.Optional;

/** Display names of the catalog breeds. */
public interface BreedNames {
  Optional<String> findName(String code);
}
