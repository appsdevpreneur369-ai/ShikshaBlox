package com.shikshablox.platform.notification;

import jakarta.mail.internet.InternetAddress;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;

@Configuration(proxyBeanMethods = false)
class EmailConfig {

  private static final Logger log = LoggerFactory.getLogger(EmailConfig.class);

  @Bean
  @ConditionalOnMissingBean(EmailSender.class)
  EmailSender emailSender(
      ObjectProvider<JavaMailSender> mailSender,
      @Value("${shikshablox.mail.from:ShikshaBlox <no-reply@shikshablox.localhost>}") String from,
      @Value("${shikshablox.mail.skip-test-addresses:false}") boolean skipTestAddresses) {
    JavaMailSender smtp = mailSender.getIfAvailable();
    if (smtp == null) {
      log.warn("No SMTP host configured (SPRING_MAIL_HOST); outgoing email is suppressed");
      // Never log the body: it can contain one-time codes.
      return message ->
          log.info("Email suppressed: to={} subject={}", mask(message.to()), message.subject());
    }
    return message -> {
      if (skipTestAddresses && isTestAddress(message.to())) {
        // Demo records use reserved domains; sending would only bounce back to our mailbox.
        log.info("Email to test address skipped: to={}", mask(message.to()));
        return;
      }
      try {
        var mime = smtp.createMimeMessage();
        var helper = new MimeMessageHelper(mime, false, StandardCharsets.UTF_8.name());
        helper.setFrom(new InternetAddress(from));
        helper.setTo(message.to());
        helper.setSubject(message.subject());
        helper.setText(message.text(), false);
        smtp.send(mime);
      } catch (Exception e) {
        log.error("Email to {} failed", mask(message.to()), e);
        throw new IllegalStateException("Email could not be sent", e);
      }
    };
  }

  /** Addresses on domains reserved for testing and examples (RFC 2606, RFC 6761). */
  static boolean isTestAddress(String email) {
    String domain = email.substring(email.lastIndexOf('@') + 1).trim().toLowerCase(Locale.ROOT);
    return TEST_DOMAINS.contains(domain)
        || TEST_TLDS.stream().anyMatch(t -> domain.equals(t) || domain.endsWith("." + t));
  }

  private static final Set<String> TEST_DOMAINS =
      Set.of("example.com", "example.net", "example.org");
  private static final Set<String> TEST_TLDS = Set.of("test", "example", "invalid", "localhost");

  static String mask(String email) {
    int at = email.indexOf('@');
    return at <= 1 ? "***" : email.charAt(0) + "***" + email.substring(at);
  }
}
