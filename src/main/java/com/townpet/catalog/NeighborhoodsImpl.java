package com.townpet.catalog;

import com.townpet.catalog.api.Neighborhoods;
import com.townpet.common.DomainProblemException;
import java.util.Collection;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

@Component
class NeighborhoodsImpl implements Neighborhoods {
  private final NeighborhoodRepository neighborhoods;

  NeighborhoodsImpl(NeighborhoodRepository neighborhoods) {
    this.neighborhoods = neighborhoods;
  }

  @Override
  public void requireKnown(@Nullable UUID id) {
    if (id != null && !neighborhoods.existsById(id)) throw new UnknownNeighborhoodException();
  }

  @Override
  public Map<UUID, String> names(Collection<? extends @Nullable UUID> ids) {
    Set<UUID> known = new HashSet<>();
    for (UUID id : ids) if (id != null) known.add(id);
    if (known.isEmpty()) return Map.of();
    return neighborhoods.findAllById(known).stream()
        .collect(Collectors.toMap(NeighborhoodEntity::getId, NeighborhoodEntity::getName));
  }
}

final class UnknownNeighborhoodException extends DomainProblemException {
  UnknownNeighborhoodException() {
    super(HttpStatus.BAD_REQUEST, "UNKNOWN_NEIGHBORHOOD");
  }
}
