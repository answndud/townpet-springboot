package com.townpet.media;

import static org.assertj.core.api.Assertions.assertThat;

import com.sun.net.httpserver.HttpServer;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.time.Clock;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class MinioObjectStorageTest {
  /** The public address passes on only files, so asking it for anything else breaks every photo. */
  @Test
  void aReadAddressIsMadeWithoutAskingThePublicAddress() throws Exception {
    HttpServer minio = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
    minio.createContext(
        "/",
        exchange -> {
          exchange.sendResponseHeaders(200, -1);
          exchange.close();
        });
    minio.start();
    try {
      MinioObjectStorage storage =
          new MinioObjectStorage(
              new MinioStorageProperties(
                  "http://127.0.0.1:" + minio.getAddress().getPort(),
                  "http://127.0.0.1:1",
                  "access",
                  "secret-key",
                  "townpet-media",
                  60),
              new SimpleMeterRegistry(),
              Clock.systemUTC());

      assertThat(storage.createReadUrl("uploads/a", Instant.now().plusSeconds(60)))
          .startsWith("http://127.0.0.1:1/townpet-media/uploads/a?");
    } finally {
      minio.stop(0);
    }
  }
}
