package com.shikshablox.platform.shared.web;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Settles who is calling before anything else reads it, because sign-in limits, form limits and the
 * audit log all depend on it. A caller can write anything into {@code X-Forwarded-For}, {@code
 * Forwarded} or {@code X-Client-IP}, so:
 *
 * <ul>
 *   <li>normally the address is the one the hosting platform appended to {@code X-Forwarded-For}
 *       (counted from the end), or the connection's own address when there is no such header;
 *   <li>{@code X-Client-IP} is believed only from our own web servers, which prove themselves with
 *       the shared value in {@code X-SB-Proxy}.
 * </ul>
 *
 * <p>The rest of the application sees the result as the remote address, as {@code X-Forwarded-For}
 * and as {@code X-Client-IP}. For a website that has not yet been updated to send the shared value,
 * its public forms can be listed so that they keep their own {@code X-Client-IP}.
 */
class ClientAddressFilter extends OncePerRequestFilter {

  static final String PROXY_HEADER = "X-SB-Proxy";
  static final String CLIENT_HEADER = "X-Client-IP";
  private static final String FORWARDED_FOR = "X-Forwarded-For";
  private static final Pattern ADDRESS = Pattern.compile("^[0-9A-Fa-f:.]{2,45}$");

  private final byte[] secret;
  private final int ownProxies;
  private final Set<String> unsignedHosts;

  /**
   * @param secret shared with our web servers; blank means no caller may name an address
   * @param ownProxies proxies of our own between the hosting platform and this application
   * @param unsignedHosts site hosts whose public forms may still send an unproven address
   */
  ClientAddressFilter(String secret, int ownProxies, Set<String> unsignedHosts) {
    this.secret =
        secret == null || secret.isBlank() ? null : secret.getBytes(StandardCharsets.UTF_8);
    this.ownProxies = Math.max(ownProxies, 0);
    this.unsignedHosts = unsignedHosts;
  }

  @Override
  protected boolean shouldNotFilterErrorDispatch() {
    return false;
  }

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain chain)
      throws ServletException, IOException {
    String named = address(request.getHeader(CLIENT_HEADER));
    String platform = fromPlatform(request);
    String visitor = named != null && fromOwnServer(request) ? named : platform;
    String forForms = named != null && unsignedAllowed(request) ? named : visitor;
    chain.doFilter(new Settled(request, visitor, forForms), response);
  }

  private boolean fromOwnServer(HttpServletRequest request) {
    String offered = request.getHeader(PROXY_HEADER);
    return secret != null
        && offered != null
        && MessageDigest.isEqual(secret, offered.getBytes(StandardCharsets.UTF_8));
  }

  private String fromPlatform(HttpServletRequest request) {
    List<String> entries = new ArrayList<>();
    Enumeration<String> lines = request.getHeaders(FORWARDED_FOR);
    while (lines != null && lines.hasMoreElements()) {
      for (String entry : lines.nextElement().split(",")) {
        if (!entry.isBlank()) {
          entries.add(entry.trim());
        }
      }
    }
    String found =
        entries.isEmpty()
            ? null
            : address(entries.get(Math.max(entries.size() - 1 - ownProxies, 0)));
    return found != null ? found : request.getRemoteAddr();
  }

  private boolean unsignedAllowed(HttpServletRequest request) {
    if (unsignedHosts.isEmpty()
        || !request.getRequestURI().startsWith("/api/public/v1/")
        || request.getQueryString() == null) {
      return false;
    }
    List<String> hosts = new ArrayList<>();
    for (String pair : request.getQueryString().split("&")) {
      if (pair.startsWith("host=")) {
        hosts.add(pair.substring("host=".length()));
      }
    }
    if (hosts.size() != 1) {
      return false;
    }
    try {
      String host = URLDecoder.decode(hosts.get(0), StandardCharsets.UTF_8);
      return unsignedHosts.contains(host.toLowerCase(Locale.ROOT));
    } catch (IllegalArgumentException badEncoding) {
      return false;
    }
  }

  private static String address(String value) {
    if (value == null) {
      return null;
    }
    String trimmed = value.trim();
    return ADDRESS.matcher(trimmed).matches() ? trimmed : null;
  }

  /** The request as the application should see it. */
  private static final class Settled extends HttpServletRequestWrapper {

    private final String visitor;
    private final String forForms;

    Settled(HttpServletRequest request, String visitor, String forForms) {
      super(request);
      this.visitor = visitor;
      this.forForms = forForms;
    }

    @Override
    public String getRemoteAddr() {
      return visitor;
    }

    @Override
    public String getRemoteHost() {
      return visitor;
    }

    @Override
    public String getHeader(String name) {
      if (hidden(name)) {
        return null;
      }
      if (FORWARDED_FOR.equalsIgnoreCase(name)) {
        return visitor;
      }
      if (CLIENT_HEADER.equalsIgnoreCase(name)) {
        return forForms;
      }
      return super.getHeader(name);
    }

    @Override
    public Enumeration<String> getHeaders(String name) {
      if (hidden(name)) {
        return Collections.emptyEnumeration();
      }
      if (FORWARDED_FOR.equalsIgnoreCase(name) || CLIENT_HEADER.equalsIgnoreCase(name)) {
        String value = getHeader(name);
        return value == null
            ? Collections.emptyEnumeration()
            : Collections.enumeration(List.of(value));
      }
      return super.getHeaders(name);
    }

    @Override
    public Enumeration<String> getHeaderNames() {
      Set<String> names = new LinkedHashSet<>();
      for (String name : Collections.list(super.getHeaderNames())) {
        if (!hidden(name)
            && !FORWARDED_FOR.equalsIgnoreCase(name)
            && !CLIENT_HEADER.equalsIgnoreCase(name)) {
          names.add(name);
        }
      }
      names.add(FORWARDED_FOR);
      names.add(CLIENT_HEADER);
      return Collections.enumeration(names);
    }

    /**
     * {@code Forwarded} would override the settled address; the proxy value is nobody's business.
     */
    private static boolean hidden(String name) {
      return "Forwarded".equalsIgnoreCase(name) || PROXY_HEADER.equalsIgnoreCase(name);
    }
  }
}
