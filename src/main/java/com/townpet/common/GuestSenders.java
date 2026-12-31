package com.townpet.common;

import jakarta.servlet.http.HttpServletRequest;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.Arrays;
import java.util.Base64;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Turns the address of a guest into a key that is the same for every request from there. A plain hash
 * would not do: there are few enough addresses to try them all, so it needs the server's secret.
 */
@Component
public final class GuestSenders {
  private final ClientAddress addresses;
  private final byte[] secret;

  public GuestSenders(
      ClientAddress addresses,
      @Value("${townpet.security.rate-limit-hmac-key:" + RequestRateLimiter.LOCAL_KEY + "}")
          String secret) {
    this.addresses = addresses;
    this.secret = secret.getBytes(StandardCharsets.UTF_8);
  }

  public GuestSender of(HttpServletRequest request) {
    try {
      Mac hmac = Mac.getInstance("HmacSHA256");
      hmac.init(new SecretKeySpec(secret, "HmacSHA256"));
      // The prefix keeps these keys from matching those of the rate limiter.
      byte[] key =
          hmac.doFinal(
              ("guest-sender:" + network(addresses.resolve(request)))
                  .getBytes(StandardCharsets.UTF_8));
      return new GuestSender(Base64.getUrlEncoder().withoutPadding().encodeToString(key));
    } catch (GeneralSecurityException exception) {
      throw new IllegalStateException("Could not protect the address of a guest", exception);
    }
  }

  /** One connection has a whole /64 of IPv6 addresses and changes between them. */
  private static String network(String address) {
    try {
      InetAddress parsed = InetAddress.ofLiteral(address);
      return parsed instanceof Inet6Address
          ? HexFormat.of().formatHex(Arrays.copyOf(parsed.getAddress(), 8))
          : parsed.getHostAddress();
    } catch (IllegalArgumentException exception) {
      return address;
    }
  }
}
