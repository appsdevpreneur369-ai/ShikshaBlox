package com.shikshablox.platform.shared.web;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.servlet.http.HttpServletRequest;
import java.util.Collections;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.filter.ForwardedHeaderFilter;

class ClientAddressFilterTest {

  private static final String SECRET = "shared-between-our-servers";

  private final ClientAddressFilter filter =
      new ClientAddressFilter(SECRET, 0, Set.of("old-site.example"));

  private static MockHttpServletRequest from(String path, String... headers) {
    var request = new MockHttpServletRequest("POST", path);
    request.setRemoteAddr("169.254.1.1");
    for (int i = 0; i < headers.length; i += 2) {
      request.addHeader(headers[i], headers[i + 1]);
    }
    return request;
  }

  /** What the application sees, after this filter and Spring's own. */
  private HttpServletRequest seen(ClientAddressFilter filter, MockHttpServletRequest request) {
    var result = new AtomicReference<HttpServletRequest>();
    var forwarded = new ForwardedHeaderFilter();
    try {
      filter.doFilter(
          request,
          new MockHttpServletResponse(),
          (first, response) ->
              forwarded.doFilter(
                  first, response, (second, ignored) -> result.set((HttpServletRequest) second)));
    } catch (Exception e) {
      throw new IllegalStateException(e);
    }
    return result.get();
  }

  @Test
  void anAddressTypedByTheCallerIsIgnored() {
    var request =
        from(
            "/api/auth/v1/login",
            "X-Forwarded-For",
            "1.1.1.1, 203.0.113.7",
            "Forwarded",
            "for=2.2.2.2",
            "X-Client-IP",
            "3.3.3.3");
    var seen = seen(filter, request);
    assertThat(seen.getRemoteAddr()).isEqualTo("203.0.113.7");
  }

  @Test
  void theFormHeaderCannotBeChosenByADirectCaller() throws Exception {
    var request =
        from(
            "/api/public/v1/enquiries", "X-Forwarded-For", "203.0.113.7", "X-Client-IP", "3.3.3.3");
    var chain = new MockFilterChain();
    filter.doFilter(request, new MockHttpServletResponse(), chain);
    var seen = (HttpServletRequest) chain.getRequest();
    assertThat(seen.getHeader("x-client-ip")).isEqualTo("203.0.113.7");
    assertThat(Collections.list(seen.getHeaders("X-Client-IP"))).containsExactly("203.0.113.7");
  }

  @Test
  void ourOwnServerNamesTheVisitor() throws Exception {
    var request =
        from(
            "/api/auth/v1/login",
            "X-Forwarded-For",
            "10.9.9.9",
            "X-Client-IP",
            "198.51.100.4",
            "X-SB-Proxy",
            SECRET);
    var chain = new MockFilterChain();
    filter.doFilter(request, new MockHttpServletResponse(), chain);
    var seen = (HttpServletRequest) chain.getRequest();
    assertThat(seen.getRemoteAddr()).isEqualTo("198.51.100.4");
    assertThat(seen.getHeader("X-Client-IP")).isEqualTo("198.51.100.4");
    assertThat(seen.getHeader("X-SB-Proxy")).isNull();
    assertThat(Collections.list(seen.getHeaderNames())).doesNotContain("X-SB-Proxy");
  }

  @Test
  void aWrongSharedValueCountsForNothing() {
    var request =
        from(
            "/api/auth/v1/login",
            "X-Forwarded-For",
            "203.0.113.7",
            "X-Client-IP",
            "3.3.3.3",
            "X-SB-Proxy",
            "guess");
    assertThat(seen(filter, request).getRemoteAddr()).isEqualTo("203.0.113.7");
  }

  @Test
  void withoutASharedValueNoCallerNamesAnAddress() {
    var request = from("/api/auth/v1/login", "X-Client-IP", "3.3.3.3", "X-SB-Proxy", "");
    var open = new ClientAddressFilter("", 0, Set.of());
    assertThat(seen(open, request).getRemoteAddr()).isEqualTo("169.254.1.1");
  }

  @Test
  void ourOwnProxiesAreSkipped() {
    var behind = new ClientAddressFilter("", 1, Set.of());
    var request = from("/api/auth/v1/login", "X-Forwarded-For", "1.1.1.1, 203.0.113.7, 10.0.0.1");
    assertThat(seen(behind, request).getRemoteAddr()).isEqualTo("203.0.113.7");
  }

  @Test
  void somethingThatIsNotAnAddressIsDropped() {
    var request = from("/api/auth/v1/login", "X-Forwarded-For", "'; drop table x; --");
    assertThat(seen(filter, request).getRemoteAddr()).isEqualTo("169.254.1.1");
  }

  @Test
  void aListedOlderWebsiteKeepsItsFormAddressButNothingElse() throws Exception {
    var request =
        from(
            "/api/public/v1/enquiries",
            "X-Forwarded-For",
            "203.0.113.7",
            "X-Client-IP",
            "198.51.100.4");
    request.setQueryString("host=Old-Site.example");
    var chain = new MockFilterChain();
    filter.doFilter(request, new MockHttpServletResponse(), chain);
    var seen = (HttpServletRequest) chain.getRequest();
    assertThat(seen.getHeader("X-Client-IP")).isEqualTo("198.51.100.4");
    assertThat(seen.getRemoteAddr()).isEqualTo("203.0.113.7");
  }

  @Test
  void theAllowanceIsForThatHostAndPublicPathsOnly() throws Exception {
    for (String[] c :
        new String[][] {
          {"/api/public/v1/enquiries", "host=another.example"},
          {"/api/public/v1/enquiries", "host=old-site.example&host=another.example"},
          {"/api/auth/v1/login", "host=old-site.example"}
        }) {
      var request = from(c[0], "X-Forwarded-For", "203.0.113.7", "X-Client-IP", "198.51.100.4");
      request.setQueryString(c[1]);
      var chain = new MockFilterChain();
      filter.doFilter(request, new MockHttpServletResponse(), chain);
      assertThat(((HttpServletRequest) chain.getRequest()).getHeader("X-Client-IP"))
          .isEqualTo("203.0.113.7");
    }
  }
}
