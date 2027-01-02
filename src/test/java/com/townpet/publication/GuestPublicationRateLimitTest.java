package com.townpet.publication;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.townpet.common.ClientAddress;
import com.townpet.common.GuestSenders;
import com.townpet.common.RequestRateLimiter;
import com.townpet.member.api.PostingGuard;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.server.ResponseStatusException;

class GuestPublicationRateLimitTest {
  @Test
  void limitsGuestPostCreationHourlyPerAddress() {
    PublicationService publications = mock(PublicationService.class);
    when(publications.createGuest(
            org.mockito.ArgumentMatchers.any(),
            org.mockito.ArgumentMatchers.anyString(),
            org.mockito.ArgumentMatchers.isNull(),
            org.mockito.ArgumentMatchers.isNull(),
            org.mockito.ArgumentMatchers.anyString(),
            org.mockito.ArgumentMatchers.anyString(),
            org.mockito.ArgumentMatchers.isNull(),
            org.mockito.ArgumentMatchers.isNull()))
        .thenReturn(mock(PublicationEntity.class));
    GuestPublicationController controller =
        new GuestPublicationController(
            publications, new RequestRateLimiter(), new ClientAddress(""), new GuestSenders(new ClientAddress(""), "k".repeat(32)), mock(PostingGuard.class));
    MockHttpServletRequest request = request("198.51.100.10");
    GuestPublicationController.CreateRequest body =
        new GuestPublicationController.CreateRequest(
            "guest-password", "title", "body", null, null, null, null);

    for (int index = 0; index < 10; index++) {
      controller.create(body, request);
    }
    assertThrows(ResponseStatusException.class, () -> controller.create(body, request));
    controller.create(body, request("198.51.100.11"));
  }

  private static MockHttpServletRequest request(String remoteAddress) {
    MockHttpServletRequest request = new MockHttpServletRequest();
    request.setRemoteAddr(remoteAddress);
    return request;
  }
}
