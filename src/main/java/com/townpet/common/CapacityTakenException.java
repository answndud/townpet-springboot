package com.townpet.common;

import java.util.Map;
import org.springframework.http.HttpStatus;

/** A capacity cannot go below the number of people who already have a place. */
public final class CapacityTakenException extends DomainProblemException {
  private final int taken;

  public CapacityTakenException(int taken) {
    super(HttpStatus.CONFLICT, "CAPACITY_TAKEN");
    this.taken = taken;
  }

  @Override
  public Map<String, Object> properties() {
    return Map.of("taken", taken);
  }
}
