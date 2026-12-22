package io.github.klebersonduarte.transferguard.accounts;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.DynamicPropertyRegistrar;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.MountableFile;

/** Starts PostgreSQL with the same user setup as Compose. */
@TestConfiguration(proxyBeanMethods = false)
public class PostgresTestConfiguration {

  private static final String OWNER_PASSWORD = "owner-test";
  private static final String APP_PASSWORD = "app-test";

  @Bean(initMethod = "start")
  PostgreSQLContainer postgres() {
    return new PostgreSQLContainer("postgres:18.7-alpine")
        .withEnv("ACCOUNTS_OWNER_PASSWORD", OWNER_PASSWORD)
        .withEnv("ACCOUNTS_APP_PASSWORD", APP_PASSWORD)
        .withCopyFileToContainer(
            MountableFile.forHostPath("../infra/postgres/create-databases.sh"),
            "/docker-entrypoint-initdb.d/create-databases.sh");
  }

  @Bean
  DynamicPropertyRegistrar databaseProperties(PostgreSQLContainer postgres) {
    return registry -> {
      registry.add(
          "ACCOUNTS_DB_URL",
          () ->
              "jdbc:postgresql://%s:%d/accounts_db"
                  .formatted(postgres.getHost(), postgres.getFirstMappedPort()));
      registry.add("ACCOUNTS_OWNER_PASSWORD", () -> OWNER_PASSWORD);
      registry.add("ACCOUNTS_APP_PASSWORD", () -> APP_PASSWORD);
    };
  }
}
