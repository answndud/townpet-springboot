package com.townpet.gathering;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.townpet.member.api.ExampleMembers;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.web.server.ResponseStatusException;

class GatheringServiceClockTest {
  private static final Instant NOW = Instant.parse("2026-06-01T09:00:00Z");
  private static final UUID ID = UUID.fromString("00000000-0000-4000-8000-000000000401");
  private static final UUID HOST = UUID.fromString("00000000-0000-4000-8000-000000000201");
  private static final UUID MEMBER = UUID.fromString("00000000-0000-4000-8000-000000000202");

  private final GatheringRepository gatherings = mock(GatheringRepository.class);
  private final GatheringParticipantRepository participants =
      mock(GatheringParticipantRepository.class);
  private final ExampleMembers examples = mock(ExampleMembers.class);
  private final GatheringService service =
      new GatheringService(gatherings, participants, mock(ApplicationEventPublisher.class), Clock.fixed(NOW, ZoneOffset.UTC), examples, mock(com.townpet.relationship.api.BlockDirectory.class));

  @Test
  void rejectsJoiningAtTheStartInstantAndAllowsOneSecondBefore() {
    when(gatherings.findForUpdate(ID)).thenReturn(Optional.of(gatheringStartingAt(NOW)));
    assertThatThrownBy(() -> service.join(ID, MEMBER))
        .isInstanceOf(ResponseStatusException.class)
        .hasMessageContaining("already started");
    verify(participants, never()).save(any());

    when(gatherings.findForUpdate(ID))
        .thenReturn(Optional.of(gatheringStartingAt(NOW.plusSeconds(1))));
    when(participants.findByGatheringIdAndMemberId(ID, MEMBER)).thenReturn(Optional.empty());
    when(participants.countByGatheringId(ID)).thenReturn(0L);
    when(participants.save(any(GatheringParticipantEntity.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));
    assertThatCode(() -> service.join(ID, MEMBER)).doesNotThrowAnyException();
  }

  @Test
  void refusesJoiningAnExampleGathering() {
    when(gatherings.findForUpdate(ID))
        .thenReturn(Optional.of(gatheringStartingAt(NOW.plusSeconds(3600))));
    doThrow(new IllegalStateException("example")).when(examples).requireReal(HOST);

    assertThatThrownBy(() -> service.join(ID, MEMBER)).hasMessage("example");
    verify(participants, never()).save(any());
  }

  private static GatheringEntity gatheringStartingAt(Instant startsAt) {
    return new GatheringEntity(ID, HOST, "산책", "설명", "마포", startsAt, 8, NOW.minusSeconds(60));
  }
}
