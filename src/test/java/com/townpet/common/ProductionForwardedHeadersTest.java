package com.townpet.common;

import static org.junit.jupiter.api.Assertions.assertEquals;

import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.net.InetAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.tomcat.autoconfigure.servlet.TomcatServletWebServerAutoConfiguration;
import org.springframework.boot.webmvc.autoconfigure.DispatcherServletAutoConfiguration;
import org.springframework.boot.webmvc.autoconfigure.WebMvcAutoConfiguration;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.ClassPathResource;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Runs the production forwarded-header strategy on a real Tomcat port, because MockMvc skips the
 * container's handling of these headers. The test connects over loopback, which stands in for the
 * nginx peer.
 */
@SpringBootTest(
    classes = ProductionForwardedHeadersTest.Probe.class,
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = "townpet.security.trusted-proxy-cidrs=127.0.0.0/8,172.16.0.0/12")
class ProductionForwardedHeadersTest {
  private static final String STRATEGY = "server.forward-headers-strategy";

  @LocalServerPort private int port;

  @DynamicPropertySource
  static void productionStrategy(DynamicPropertyRegistry registry) throws IOException {
    Object strategy =
        new YamlPropertySourceLoader()
            .load("production", new ClassPathResource("application-production.yml"))
            .getFirst()
            .getProperty(STRATEGY);
    registry.add(STRATEGY, () -> String.valueOf(strategy));
  }

  @Test
  void resolvesTheClientFromTheRightOfTheForwardedChain() throws IOException {
    // Sent value, then the client as seen by Caddy, then Caddy as seen by nginx.
    assertEquals(
        "203.0.113.7 http://townpet.example:80 secure=false",
        probe("X-Forwarded-For: 9.9.9.9, 203.0.113.7, 172.18.0.3", "X-Forwarded-Proto: http"));
  }

  @Test
  void ignoresAClientSuppliedForwardedHeader() throws IOException {
    assertEquals(
        "203.0.113.7 http://townpet.example:80 secure=false",
        probe("Forwarded: for=9.9.9.9", "X-Forwarded-For: 203.0.113.7, 172.18.0.3"));
  }

  @Test
  void keepsTheSchemeAndHostReportedByTheProxy() throws IOException {
    assertEquals(
        "203.0.113.7 https://public.example:443 secure=true",
        probe(
            "X-Forwarded-For: 203.0.113.7",
            "X-Forwarded-Proto: https",
            "X-Forwarded-Host: public.example"));
  }

  private String probe(String... headers) throws IOException {
    String request =
        "GET /probe HTTP/1.1\r\nHost: townpet.example\r\nConnection: close\r\n"
            + String.join("\r\n", List.of(headers))
            + "\r\n\r\n";
    try (Socket socket = new Socket(InetAddress.getLoopbackAddress(), port)) {
      socket.getOutputStream().write(request.getBytes(StandardCharsets.US_ASCII));
      String response = new String(socket.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
      return response.substring(response.indexOf("\r\n\r\n") + 4);
    }
  }

  @Configuration(proxyBeanMethods = false)
  @ImportAutoConfiguration({
    TomcatServletWebServerAutoConfiguration.class,
    DispatcherServletAutoConfiguration.class,
    WebMvcAutoConfiguration.class
  })
  @Import({ClientAddress.class, ProbeController.class})
  static class Probe {}

  @RestController
  static class ProbeController {
    private final ClientAddress clientAddress;

    ProbeController(ClientAddress clientAddress) {
      this.clientAddress = clientAddress;
    }

    @GetMapping("/probe")
    String probe(HttpServletRequest request) {
      return "%s %s://%s:%d secure=%s"
          .formatted(
              clientAddress.resolve(request),
              request.getScheme(),
              request.getServerName(),
              request.getServerPort(),
              request.isSecure());
    }
  }
}
