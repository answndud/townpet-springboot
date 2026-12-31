package com.townpet.lostfound;

import com.townpet.common.DomainProblemException;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.lang.Nullable;

/** Where an animal was seen: a neighborhood, a point for the public map grid, or both. */
record Place(
    @Nullable UUID neighborhoodId, @Nullable Double latitude, @Nullable Double longitude) {
  Place {
    if ((latitude == null) != (longitude == null)) throw new PlaceRequiredException();
  }

  /** On an edit this means that the place stays as it is. */
  boolean isEmpty() {
    return neighborhoodId == null && latitude == null;
  }

  void require() {
    if (isEmpty()) throw new PlaceRequiredException();
  }

  // Public locations are kept on a 0.0025 degree grid (about 250 m); V070 applies the same rounding.
  @Nullable
  Double publicLatitude() {
    return approximate(latitude);
  }

  @Nullable
  Double publicLongitude() {
    return approximate(longitude);
  }

  @Nullable
  private static Double approximate(@Nullable Double degrees) {
    return degrees == null ? null : Math.rint(degrees * 400) / 400;
  }
}

/** The point that anyone may read. */
record ApproximateLocation(double latitude, double longitude) {
  /** Null when only a neighborhood was named, so that nobody takes its middle for the place. */
  @Nullable
  static ApproximateLocation of(Place place) {
    Double latitude = place.latitude();
    Double longitude = place.longitude();
    return latitude == null || longitude == null
        ? null
        : new ApproximateLocation(latitude, longitude);
  }
}

final class PlaceRequiredException extends DomainProblemException {
  PlaceRequiredException() {
    super(HttpStatus.BAD_REQUEST, "PLACE_REQUIRED");
  }
}
