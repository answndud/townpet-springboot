package com.townpet.identity;

import com.townpet.common.CurrentMember;
import com.townpet.common.MemberOnly;
import com.townpet.identity.NotificationEmailSettings.Choice;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
class NotificationEmailController {
  static final String UNSUBSCRIBE_PATH = "/api/v1/notification-emails/unsubscribe";

  private final NotificationEmailSettings settings;

  NotificationEmailController(NotificationEmailSettings settings) {
    this.settings = settings;
  }

  @GetMapping("/api/v1/members/me/notification-emails")
  @MemberOnly
  Settings find(@CurrentMember UUID memberId) {
    Choice choice = settings.find(memberId);
    return new Settings(
        settings.address(memberId), choice.sightings(), choice.comments(), choice.applications());
  }

  @PutMapping("/api/v1/members/me/notification-emails")
  @MemberOnly
  Choice save(@CurrentMember UUID memberId, @RequestBody Choice choice) {
    return settings.save(memberId, choice);
  }

  /** Called by our page and by mail programs, which have neither a session nor a CSRF token. */
  @PostMapping(UNSUBSCRIBE_PATH)
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void unsubscribe(@RequestParam String token) {
    settings.turnOff(token);
  }

  /** The address the member signed up with, and what is sent there. */
  record Settings(
      String email, boolean sightings, boolean comments, boolean applications) {}
}
