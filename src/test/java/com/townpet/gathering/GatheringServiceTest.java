package com.townpet.gathering;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

import com.townpet.member.api.ExampleMembers;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;

class GatheringServiceTest {
  @Test
  void listAggregatesParticipantCountsWithOneQueryForAllGatherings() {
    GatheringRepository gatherings = mock(GatheringRepository.class);
    GatheringParticipantRepository participants = mock(GatheringParticipantRepository.class);
    List<GatheringEntity> entities = java.util.stream.IntStream.range(0, 100)
        .mapToObj(i -> new GatheringEntity(UUID.randomUUID(), UUID.randomUUID(), "g" + i, "d", "l", Instant.now(), 10))
        .toList();
    when(gatherings.findUpcoming(
        eq(GatheringStatus.ACTIVE), any(), any(), any(), anyCollection(), anyBoolean(), any(), any())).thenReturn(entities);
    when(participants.countByGatheringIdIn(anyCollection())).thenReturn(List.of());

    List<GatheringService.GatheringView> result = new GatheringService(gatherings, participants, mock(ApplicationEventPublisher.class), java.time.Clock.systemUTC(), mock(ExampleMembers.class), mock(com.townpet.relationship.api.BlockDirectory.class)).list(java.util.Set.of(), null, null, 100).items();

    assertThat(result).hasSize(100);
    verify(participants).countByGatheringIdIn(argThat(ids -> ids.size() == 100));
    verify(participants, never()).countByGatheringId(any());
  }
}
