package com.townpet.welfare;

import com.townpet.common.DomainProblemException;
import org.springframework.http.HttpStatus;

/** Volunteer opportunity and hospital review failures that clients can act on. */
final class VolunteerNotFoundException extends DomainProblemException {
  VolunteerNotFoundException() {
    super(HttpStatus.NOT_FOUND, "VOLUNTEER_NOT_FOUND");
  }
}

/** The opportunity is closed, started, full, or the member already applied. */
final class VolunteerStateException extends DomainProblemException {
  VolunteerStateException(String message) {
    super(HttpStatus.CONFLICT, "VOLUNTEER_STATE_CONFLICT", message);
  }
}

final class HospitalReviewAlreadyExistsException extends DomainProblemException {
  HospitalReviewAlreadyExistsException() {
    super(HttpStatus.CONFLICT, "HOSPITAL_REVIEW_ALREADY_EXISTS");
  }
}

final class WelfarePostNotFoundException extends DomainProblemException {
  WelfarePostNotFoundException() {
    super(HttpStatus.NOT_FOUND, "WELFARE_POST_NOT_FOUND");
  }
}

final class WelfareOwnershipException extends DomainProblemException {
  WelfareOwnershipException() {
    super(HttpStatus.FORBIDDEN, "WELFARE_OWNERSHIP");
  }
}

/** The post changed since the author loaded it, or it is closed. */
final class WelfareEditConflictException extends DomainProblemException {
  WelfareEditConflictException() {
    super(HttpStatus.CONFLICT, "WELFARE_EDIT_CONFLICT");
  }
}
