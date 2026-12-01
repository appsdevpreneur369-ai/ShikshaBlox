package com.shikshablox.modules.integrations;

import com.shikshablox.platform.shared.web.ApiException;
import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.Locale;

/**
 * Keeps webhooks from being pointed at our own network: only an https address with a public host
 * name is accepted, and every address the name resolves to is checked again before each delivery.
 */
final class WebhookGuard {

  private WebhookGuard() {}

  static URI check(String url) {
    URI u;
    try {
      u = new URI(url == null ? "" : url.trim());
    } catch (URISyntaxException e) {
      throw refuse("This is not a web address.");
    }
    String host = u.getHost() == null ? "" : u.getHost().toLowerCase(Locale.ROOT);
    if (!"https".equalsIgnoreCase(u.getScheme()) || host.isEmpty()) {
      throw refuse("Use an address that starts with https://.");
    }
    if (u.getUserInfo() != null || u.getFragment() != null) {
      throw refuse("Leave user names and # parts out of the address.");
    }
    if (u.getPort() != -1 && u.getPort() != 443 && u.getPort() != 8443) {
      throw refuse("Use port 443 or 8443.");
    }
    boolean literal = host.startsWith("[") || host.matches("[0-9.]+");
    if (literal
        || !host.contains(".")
        || host.endsWith(".")
        || host.equals("localhost")
        || host.endsWith(".localhost")
        || host.endsWith(".local")
        || host.endsWith(".internal")) {
      throw refuse("Use a public host name, not an address inside a network.");
    }
    return u;
  }

  /** Whether an address is on the public internet. */
  static boolean isPublic(InetAddress a) {
    if (a.isAnyLocalAddress()
        || a.isLoopbackAddress()
        || a.isLinkLocalAddress()
        || a.isSiteLocalAddress()
        || a.isMulticastAddress()) {
      return false;
    }
    byte[] b = a.getAddress();
    if (a instanceof Inet4Address) {
      int first = b[0] & 0xff;
      int second = b[1] & 0xff;
      // This network, carrier-grade NAT, IETF protocol assignments, benchmarking and reserved.
      return !(first == 0
          || first == 100 && second >= 64 && second < 128
          || first == 192 && second == 0 && (b[2] & 0xff) == 0
          || first == 198 && (second == 18 || second == 19)
          || first >= 240);
    }
    if (a instanceof Inet6Address) {
      // Only global unicast (2000::/3), without the 6to4 range that can embed a private address.
      boolean global = (b[0] & 0xe0) == 0x20;
      boolean sixToFour = (b[0] & 0xff) == 0x20 && b[1] == 0x02;
      return global && !sixToFour;
    }
    return false;
  }

  private static ApiException refuse(String message) {
    return ApiException.badRequest("invalid_url", message);
  }
}
