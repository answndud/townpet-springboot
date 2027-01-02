package com.townpet.notification;

import com.townpet.notification.api.OperatorAlert;
import java.net.http.HttpClient;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.web.client.RestClient;

/** Also tells the operators on Discord, so that they learn of it without opening the site. */
@Component
class DiscordAlertListener {
  private static final Logger log = LoggerFactory.getLogger(DiscordAlertListener.class);
  private static final Duration TIMEOUT = Duration.ofSeconds(5);
  private static final DateTimeFormatter KOREAN_TIME =
      DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(ZoneId.of("Asia/Seoul"));

  private final String webhook;
  private final String site;
  private final RestClient http;

  DiscordAlertListener(
      @Value("${townpet.alerts.webhook-url:}") String webhook,
      @Value("${townpet.email.public-base-url}") String site) {
    this.webhook = webhook.trim();
    this.site = site.replaceAll("/+$", "");
    JdkClientHttpRequestFactory requests =
        new JdkClientHttpRequestFactory(HttpClient.newBuilder().connectTimeout(TIMEOUT).build());
    requests.setReadTimeout(TIMEOUT);
    this.http = RestClient.builder().requestFactory(requests).build();
  }

  /**
   * Never throws: the event would be sent again after every restart. Without a transaction, because
   * a slow Discord would otherwise hold the database connections that visitors need.
   */
  @ApplicationModuleListener(propagation = Propagation.NOT_SUPPORTED)
  void send(OperatorAlert alert) {
    if (webhook.isEmpty()) return;
    try {
      http.post()
          .uri(java.net.URI.create(webhook))
          .contentType(MediaType.APPLICATION_JSON)
          .body(
              Map.of(
                  "content",
                  // The angle brackets keep Discord from opening the page for a preview.
                  "TownPet: %s (%s)\n%s\n<%s%s>"
                      .formatted(
                          alert.title(),
                          KOREAN_TIME.format(sentAt(alert)),
                          alert.body(),
                          site,
                          alert.targetPath()),
                  "allowed_mentions",
                  Map.of("parse", List.of())))
          .retrieve()
          .toBodilessEntity();
      log.info("event=discord_alert outcome=success type={}", alert.type());
    } catch (RuntimeException exception) {
      // The exception text can hold the address, and whoever has the address can post there.
      log.warn(
          "event=discord_alert outcome=failure type={} error={}",
          alert.type(),
          exception.getClass().getSimpleName());
    }
  }

  /** The id is a UUIDv7, which starts with the time it was made. */
  private static Instant sentAt(OperatorAlert alert) {
    return Instant.ofEpochMilli(alert.eventId().getMostSignificantBits() >>> 16);
  }
}
