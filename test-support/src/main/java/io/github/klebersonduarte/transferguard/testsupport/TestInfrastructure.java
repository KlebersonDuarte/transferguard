package io.github.klebersonduarte.transferguard.testsupport;

import java.io.IOException;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.DynamicPropertyRegistrar;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.MountableFile;

@TestConfiguration(proxyBeanMethods = false)
public class TestInfrastructure {

  public static final String OWNER_PASSWORD = "owner-test";
  public static final String AUDITOR_PASSWORD = "auditor-test";
  private static final String APP_PASSWORD = "app-test";

  @Bean(initMethod = "start")
  PostgreSQLContainer postgres() {
    return new PostgreSQLContainer("postgres:18.7-alpine")
        .withEnv("ACCOUNTS_OWNER_PASSWORD", OWNER_PASSWORD)
        .withEnv("ACCOUNTS_APP_PASSWORD", APP_PASSWORD)
        .withEnv("TRANSFERS_OWNER_PASSWORD", OWNER_PASSWORD)
        .withEnv("TRANSFERS_APP_PASSWORD", APP_PASSWORD)
        .withEnv("RISK_OWNER_PASSWORD", OWNER_PASSWORD)
        .withEnv("RISK_APP_PASSWORD", APP_PASSWORD)
        .withEnv("AUDITOR_PASSWORD", AUDITOR_PASSWORD)
        .withCopyFileToContainer(
            MountableFile.forHostPath("../infra/postgres/create-databases.sh"),
            "/docker-entrypoint-initdb.d/create-databases.sh");
  }

  @Bean(initMethod = "start")
  KafkaContainer kafka() {
    return new KafkaContainer("apache/kafka:4.4.0")
        .withEnv("KAFKA_AUTO_CREATE_TOPICS_ENABLE", "false");
  }

  @Bean
  TokenIssuer tokenIssuer() throws IOException {
    return new TokenIssuer();
  }

  @Bean
  DynamicPropertyRegistrar infrastructureProperties(
      PostgreSQLContainer postgres, KafkaContainer kafka, TokenIssuer tokens) {
    return registry -> {
      registry.add("DB_HOST", postgres::getHost);
      registry.add("DB_PORT", postgres::getFirstMappedPort);
      registry.add("DB_OWNER_PASSWORD", () -> OWNER_PASSWORD);
      registry.add("DB_APP_PASSWORD", () -> APP_PASSWORD);
      registry.add("KAFKA_BOOTSTRAP_SERVERS", kafka::getBootstrapServers);
      registry.add("AUTH_ISSUER", () -> TokenIssuer.ISSUER);
      registry.add("AUTH_KEYS_URL", tokens::keysUrl);
    };
  }

  @Bean
  TopicReader topicReader(KafkaContainer kafka) {
    return new TopicReader(kafka);
  }
}
