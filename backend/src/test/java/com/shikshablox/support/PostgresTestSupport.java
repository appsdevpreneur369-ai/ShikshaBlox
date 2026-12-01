package com.shikshablox.support;

import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * Shared PostgreSQL 16 container (one per JVM) configured exactly like production: Flyway runs as
 * the owner role, the application connects as the non-owner {@code sb_app} role so RLS applies.
 *
 * <p>Where Docker is not available, set {@code SB_TEST_DB_URL} to a throwaway database prepared
 * with {@code db/test-init/roles.sql} (see {@code scripts/local-stack/run.sh it}).
 */
public abstract class PostgresTestSupport {

  private static final String EXTERNAL = System.getenv("SB_TEST_DB_URL");
  private static final PostgreSQLContainer<?> CONTAINER = EXTERNAL == null ? start() : null;

  private static PostgreSQLContainer<?> start() {
    var container =
        new PostgreSQLContainer<>(DockerImageName.parse("postgres:16-alpine"))
            .withInitScript("db/test-init/roles.sql");
    container.start();
    return container;
  }

  protected static String jdbcUrl() {
    return CONTAINER == null ? EXTERNAL : CONTAINER.getJdbcUrl();
  }

  @DynamicPropertySource
  static void datasource(DynamicPropertyRegistry registry) {
    registry.add("spring.datasource.url", PostgresTestSupport::jdbcUrl);
    registry.add("spring.datasource.username", () -> "sb_app");
    registry.add("spring.datasource.password", () -> "sb_app_test");
    registry.add("spring.flyway.user", () -> "sb_owner");
    registry.add("spring.flyway.password", () -> "sb_owner_test");
  }
}
