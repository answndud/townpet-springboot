package com.townpet.engagement;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.townpet.common.ClientAddress;
import com.townpet.common.GuestSenders;
import com.townpet.common.RequestRateLimiter;
import com.townpet.member.api.PostingGuard;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.server.ResponseStatusException;

class GuestCommentRateLimitTest {
  @Test
  void limitsGuestCommentCreationPerPostAndRejectsExactDuplicates() {
    CommentService comments = mock(CommentService.class);
    when(comments.createGuest(
            org.mockito.ArgumentMatchers.any(),
            org.mockito.ArgumentMatchers.anyString(),
            org.mockito.ArgumentMatchers.any(),
            org.mockito.ArgumentMatchers.any(),
            org.mockito.ArgumentMatchers.anyString()))
        .thenReturn(mock(CommentEntity.class));
    GuestCommentController controller =
        new GuestCommentController(comments, new RequestRateLimiter(), new ClientAddress(""), new GuestSenders(new ClientAddress(""), "k".repeat(32)), mock(PostingGuard.class));
    UUID publication = UUID.randomUUID();
    MockHttpServletRequest request = new MockHttpServletRequest();
    request.setRemoteAddr("198.51.100.11");
    GuestCommentController.CreateRequest body =
        new GuestCommentController.CreateRequest("guest-password", "comment", null);

    for (int index = 0; index < 5; index++) {
      controller.create(
          null,
          publication,
          new GuestCommentController.CreateRequest(
              body.password(), "comment " + index, null),
          request);
    }
    assertThrows(
        ResponseStatusException.class,
        () -> controller.create(null, publication, new GuestCommentController.CreateRequest(
            body.password(), "comment 5", null), request));
    GuestCommentController duplicateController =
        new GuestCommentController(comments, new RequestRateLimiter(), new ClientAddress(""), new GuestSenders(new ClientAddress(""), "k".repeat(32)), mock(PostingGuard.class));
    duplicateController.create(null, publication, body, request);
    assertThrows(
        ResponseStatusException.class,
        () -> duplicateController.create(null, publication, body, request));
  }
}
