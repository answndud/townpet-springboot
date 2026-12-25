package com.townpet.catalog;

import com.townpet.catalog.api.BreedNames;
import java.util.Optional;
import org.springframework.stereotype.Component;

@Component
class BreedNamesImpl implements BreedNames {
  private final BreedRepository breeds;

  BreedNamesImpl(BreedRepository breeds) {
    this.breeds = breeds;
  }

  @Override
  public Optional<String> findName(String code) {
    return breeds.findByCode(code).map(BreedEntity::getName);
  }
}
