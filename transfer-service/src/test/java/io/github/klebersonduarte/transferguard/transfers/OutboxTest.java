package io.github.klebersonduarte.transferguard.transfers;

import static io.github.klebersonduarte.transferguard.common.messaging.Topics.ACCOUNTS_COMMANDS;
import static org.awaitility.Awaitility.await;

import io.github.klebersonduarte.transferguard.testsupport.TopicReader;
import java.time.Duration;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

class OutboxTest extends IntegrationTest {

  @Autowired JdbcClient jdbc;
  @Autowired TopicReader topics;

  @Test
  void missingTopicDoesNotBlockTheOthers() throws Exception {
    UUID blocked = UUID.randomUUID();
    jdbc.sql(
            """
            INSERT INTO outbox (message_id, topic, message_key, payload)
            VALUES (:id, 'missing.topic', :id::text, ''::bytea)
            """)
        .param("id", blocked)
        .update();
    try {
      UUID transferId = newTransfer();
      await()
          .atMost(Duration.ofSeconds(20))
          .until(() -> topics.read(ACCOUNTS_COMMANDS, transferId.toString()).size() == 1);
    } finally {
      jdbc.sql("UPDATE outbox SET published_at = now() WHERE message_id = ?")
          .param(blocked)
          .update();
    }
  }
}
