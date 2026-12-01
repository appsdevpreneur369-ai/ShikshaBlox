package com.shikshablox.modules.integrations;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.shikshablox.platform.shared.web.ApiException;
import java.net.InetAddress;
import org.junit.jupiter.api.Test;

class WebhookGuardTest {

  @Test
  void onlyPublicHttpsNamesAreAccepted() {
    assertThat(WebhookGuard.check("https://hooks.example.com/a?b=1").getHost())
        .isEqualTo("hooks.example.com");
    for (String bad :
        new String[] {
          "http://hooks.example.com",
          "https://localhost/x",
          "https://127.0.0.1/x",
          "https://[::1]/x",
          "https://2130706433/x",
          "https://metadata.google.internal/x",
          "https://printer.local",
          "https://intranet/x",
          "https://user@hooks.example.com",
          "https://hooks.example.com:5432",
          "ftp://hooks.example.com",
          "",
          null
        }) {
      assertThatThrownBy(() -> WebhookGuard.check(bad))
          .as(String.valueOf(bad))
          .isInstanceOf(ApiException.class);
    }
  }

  @Test
  void privateAndSpecialAddressesAreRefused() throws Exception {
    for (String ip :
        new String[] {
          "127.0.0.1",
          "10.0.0.5",
          "172.16.1.1",
          "192.168.1.1",
          "169.254.169.254",
          "100.64.0.1",
          "0.0.0.0",
          "224.0.0.1",
          "198.18.0.1",
          "255.255.255.255",
          "::1",
          "fe80::1",
          "fd00::1",
          "::ffff:10.0.0.1",
          "2002:0a00:0001::1",
          "64:ff9b::a00:1"
        }) {
      assertThat(WebhookGuard.isPublic(InetAddress.getByName(ip))).as(ip).isFalse();
    }
    assertThat(WebhookGuard.isPublic(InetAddress.getByName("93.184.216.34"))).isTrue();
    assertThat(WebhookGuard.isPublic(InetAddress.getByName("2606:2800:220:1::1"))).isTrue();
  }
}
