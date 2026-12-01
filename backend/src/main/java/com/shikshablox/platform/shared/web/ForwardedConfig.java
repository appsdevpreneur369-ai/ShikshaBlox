package com.shikshablox.platform.shared.web;

import jakarta.servlet.DispatcherType;
import java.util.Arrays;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.web.filter.ForwardedHeaderFilter;

/**
 * Handles the headers added by proxies. {@code server.forward-headers-strategy} is {@code none} so
 * that the visitor's address is settled first and Spring's filter then reads only that.
 */
@Configuration(proxyBeanMethods = false)
class ForwardedConfig {

  @Bean
  FilterRegistrationBean<ClientAddressFilter> clientAddressFilter(
      @Value("${shikshablox.security.proxy-secret:}") String secret,
      @Value("${shikshablox.security.trusted-proxy-hops:0}") int hops,
      @Value("${shikshablox.security.unsigned-client-ip-hosts:}") String unsignedHosts) {
    Set<String> hosts =
        Arrays.stream(unsignedHosts.split(","))
            .map(h -> h.trim().toLowerCase(Locale.ROOT))
            .filter(h -> !h.isEmpty())
            .collect(Collectors.toUnmodifiableSet());
    var registration = new FilterRegistrationBean<>(new ClientAddressFilter(secret, hops, hosts));
    registration.setOrder(Ordered.HIGHEST_PRECEDENCE);
    registration.setDispatcherTypes(DispatcherType.REQUEST, DispatcherType.ERROR);
    return registration;
  }

  @Bean
  FilterRegistrationBean<ForwardedHeaderFilter> forwardedHeaderFilter() {
    var registration = new FilterRegistrationBean<>(new ForwardedHeaderFilter());
    registration.setOrder(Ordered.HIGHEST_PRECEDENCE + 1);
    registration.setDispatcherTypes(
        DispatcherType.REQUEST, DispatcherType.ASYNC, DispatcherType.ERROR);
    return registration;
  }
}
