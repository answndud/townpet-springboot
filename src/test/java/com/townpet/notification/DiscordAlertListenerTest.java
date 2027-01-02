package com.townpet.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import com.sun.net.httpserver.HttpServer;
import com.townpet.notification.api.OperatorAlert;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class DiscordAlertListenerTest {
  private static final OperatorAlert ALERT =
      new OperatorAlert("REPORT", "새 신고가 들어왔습니다", "신고 화면에서 확인해 주세요.", "/admin/reports/1");

  private final List<String> received = new CopyOnWriteArrayList<>();
  private HttpServer discord;
  private volatile int answer = 204;

  @BeforeEach
  void startDiscord() throws IOException {
    discord = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
    discord.createContext(
        "/hook",
        exchange -> {
          received.add(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
          exchange.sendResponseHeaders(answer, -1);
          exchange.close();
        });
    discord.start();
  }

  @AfterEach
  void stopDiscord() {
    discord.stop(0);
  }

  @Test
  void sendsTheTitleTheTimeAndTheLink() {
    listener(address()).send(ALERT);

    assertThat(received).hasSize(1);
    assertThat(received.getFirst())
        .containsPattern("TownPet: 새 신고가 들어왔습니다 \\(20\\d\\d-\\d\\d-\\d\\d \\d\\d:\\d\\d\\)")
        .contains("신고 화면에서 확인해 주세요.", "<https://townpet.test/admin/reports/1>");
  }

  @Test
  void aFailureOfDiscordDoesNotReachTheSite() {
    answer = 500;
    assertThatCode(() -> listener(address()).send(ALERT)).doesNotThrowAnyException();
    assertThat(received).hasSize(1);

    discord.stop(0);
    assertThatCode(() -> listener(address()).send(ALERT)).doesNotThrowAnyException();
    assertThatCode(() -> listener("not an address").send(ALERT))
        .doesNotThrowAnyException();
  }

  @Test
  void sendsNothingWithoutAnAddress() {
    listener("").send(ALERT);
    assertThat(received).isEmpty();
  }

  private static DiscordAlertListener listener(String webhook) {
    return new DiscordAlertListener(webhook, "https://townpet.test/");
  }

  private String address() {
    return "http://localhost:" + discord.getAddress().getPort() + "/hook";
  }
}
