package com.shikshablox.platform.notification;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class EmailConfigTest {

  @Test
  void reservedTestDomainsAreRecognised() {
    assertThat(EmailConfig.isTestAddress("admin@greenfield.test")).isTrue();
    assertThat(EmailConfig.isTestAddress("parent@example.test")).isTrue();
    assertThat(EmailConfig.isTestAddress("a@EXAMPLE.com")).isTrue();
    assertThat(EmailConfig.isTestAddress("a@mail.example")).isTrue();
    assertThat(EmailConfig.isTestAddress("a@shikshablox.localhost")).isTrue();
    assertThat(EmailConfig.isTestAddress("a@x.invalid")).isTrue();
  }

  @Test
  void realDomainsAreSent() {
    assertThat(EmailConfig.isTestAddress("prasanna@moriah.school")).isFalse();
    assertThat(EmailConfig.isTestAddress("someone@gmail.com")).isFalse();
    assertThat(EmailConfig.isTestAddress("a@contest.in")).isFalse();
    assertThat(EmailConfig.isTestAddress("a@myexample.com")).isFalse();
  }
}
