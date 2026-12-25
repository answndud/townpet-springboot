package com.townpet.welfare.api;

import java.util.UUID;

public interface HospitalReviewDirectory {
  boolean exists(UUID reviewId);
}
