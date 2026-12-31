package com.townpet.trustsafety;

import com.townpet.common.CurrentMember;
import com.townpet.common.DeletableContent;
import com.townpet.common.MemberOnly;
import com.townpet.notification.api.NotificationEvent;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Lets members delete their own posts other than publications, reviews and sightings. */
@RestController
@RequestMapping("/api/v1/contents")
class OwnContentController {
  private final List<DeletableContent> contents;
  private final ApplicationEventPublisher events;
  private final Clock clock;

  OwnContentController(
      List<DeletableContent> contents, ApplicationEventPublisher events, Clock clock) {
    this.contents = contents;
    this.events = events;
    this.clock = clock;
  }

  @DeleteMapping("/{kind}/{id}")
  @MemberOnly
  @Transactional
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void delete(@PathVariable String kind, @PathVariable UUID id, @CurrentMember UUID member) {
    DeletableContent content =
        contents.stream()
            .filter(candidate -> candidate.kind().equals(kind))
            .findFirst()
            .orElseThrow(DeletableContent.NotFoundException::new);
    DeletableContent.Deleted deleted = content.delete(member, id, Instant.now(clock));
    for (UUID involved : deleted.involved()) {
      events.publishEvent(
          NotificationEvent.planDeleted(
              involved, member, content.notificationType(), deleted.title()));
    }
  }
}
