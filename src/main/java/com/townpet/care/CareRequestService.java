package com.townpet.care;

import java.time.Clock;
import java.time.Instant;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class CareRequestService {
  private final CareRequestRepository requests;
  private final Clock clock;

  CareRequestService(CareRequestRepository requests,
      Clock clock) {
    this.requests = requests;
    this.clock = clock;
  }

  @Transactional(readOnly = true)
  List<CareRequestEntity> open() {
    return requests.findTop100ByStatusAndHiddenAtIsNullAndStartsAtAfterOrderByStartsAtAscIdAsc(
        CareRequestStatus.OPEN, Instant.now(clock));
  }

  @Transactional(readOnly = true)
  Optional<CareRequestEntity> get(UUID id) {
    return requests.findByIdAndHiddenAtIsNull(id);
  }

  @Transactional
  CreateResult create(
      UUID memberId,
      String title,
      String description,
      String location,
      Instant startsAt,
      Instant endsAt,
      String rewardHint) {
    if (!endsAt.isAfter(startsAt))
      throw new CareInvalidRequestException("endsAt must be after startsAt");
    CareRequestEntity request =
        requests.saveAndFlush(
            new CareRequestEntity(
                memberId,
                title,
                description,
                location,
                startsAt,
                endsAt,
                rewardHint,
                Instant.now(clock)));
    return new CreateResult(request);
  }

  @Transactional
  void cancel(UUID memberId, UUID id, long version) {
    CareRequestEntity request =
        requests
            .findByIdAndStatusAndHiddenAtIsNull(id, CareRequestStatus.OPEN)
            .orElseThrow(CareNotFoundException::new);
    if (!request.getRequesterMemberId().equals(memberId)) throw new CareAccessDeniedException();
    if (request.getVersion() != version) throw new CareVersionConflictException();
    request.cancel(Instant.now(clock));
    requests.saveAndFlush(request);
  }

  record CreateResult(CareRequestEntity request) {}
}
