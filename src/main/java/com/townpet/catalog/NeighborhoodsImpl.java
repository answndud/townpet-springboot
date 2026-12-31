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
  public Surroundings around(UUID id, int radiusMeters) {
    NeighborhoodEntity middle =
        neighborhoods.findById(id).orElseThrow(UnknownNeighborhoodException::new);
    Set<UUID> ids = new HashSet<>(Set.of(id));
    for (NeighborhoodEntity other : neighborhoods.findAll())
      if (meters(middle, other) <= radiusMeters) ids.add(other.getId());
    return new Surroundings(ids, middle.getLatitude(), middle.getLongitude());
  }

  /** Korea is small enough to treat as flat. */
  private static double meters(NeighborhoodEntity from, NeighborhoodEntity to) {
    Double latitude = from.getLatitude();
    Double longitude = from.getLongitude();
    Double otherLatitude = to.getLatitude();
    Double otherLongitude = to.getLongitude();
    if (latitude == null || longitude == null || otherLatitude == null || otherLongitude == null)
      return Double.POSITIVE_INFINITY;
    return Math.hypot(
        (otherLatitude - latitude) * 111_000,
        (otherLongitude - longitude) * 111_000 * Math.cos(Math.toRadians(latitude)));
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
