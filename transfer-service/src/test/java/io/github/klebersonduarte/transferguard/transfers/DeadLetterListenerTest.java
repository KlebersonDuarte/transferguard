package io.github.klebersonduarte.transferguard.transfers;

import static io.github.klebersonduarte.transferguard.common.messaging.Topics.ACCOUNTS_EVENTS;
import static io.github.klebersonduarte.transferguard.common.messaging.Topics.RISK_COMMANDS;
import static io.github.klebersonduarte.transferguard.common.messaging.Topics.deadLetter;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.awaitility.Awaitility.await;

import java.nio.ByteBuffer;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.kafka.core.KafkaTemplate;

class DeadLetterListenerTest extends IntegrationTest {

  @Autowired KafkaTemplate<String, byte[]> kafka;
  @Autowired JdbcClient jdbc;

  private final String key = UUID.randomUUID().toString();

  private record StoredLetter(
      String originalTopic, long originalOffset, byte[] payload, String errorType) {}

  private List<StoredLetter> stored() {
    return jdbc.sql(
            """
            SELECT original_topic, original_offset, payload, error_type
            FROM dead_letters WHERE message_key = ? ORDER BY original_offset
            """)
        .param(key)
        .query(StoredLetter.class)
        .list();
  }

  private void awaitStored(int count) {
    await().atMost(Duration.ofSeconds(20)).untilAsserted(() -> assertThat(stored()).hasSize(count));
  }

  private void sendFromRiskService(long offset, byte[] payload) {
    sendFromRiskService(offset, 1_700_000_000_000L, payload);
  }

  private void sendFromRiskService(long offset, long timestamp, byte[] payload) {
    var message = new ProducerRecord<>(deadLetter(RISK_COMMANDS), key, payload);
    message
        .headers()
        .add("kafka_dlt-original-topic", RISK_COMMANDS.getBytes())
        .add("kafka_dlt-original-partition", ByteBuffer.allocate(4).putInt(1).array())
        .add("kafka_dlt-original-offset", ByteBuffer.allocate(8).putLong(offset).array())
        .add("kafka_dlt-original-timestamp", ByteBuffer.allocate(8).putLong(timestamp).array())
        .add("kafka_dlt-exception-fqcn", "AssessmentException".getBytes());
    kafka.send(message);
  }

  @Test
  void corruptedMessageIsStoredWithItsCause() {
    byte[] garbage = "garbage".getBytes();
    kafka.send(ACCOUNTS_EVENTS, key, garbage);

    awaitStored(1);
    StoredLetter letter = stored().getFirst();
    assertThat(letter.originalTopic()).isEqualTo(ACCOUNTS_EVENTS);
    assertThat(letter.payload()).isEqualTo(garbage);
    assertThat(letter.errorType()).isEqualTo("InvalidMessageException");
  }

  @Test
  void repeatedDeliveryIsStoredOnce() {
    long offset = System.nanoTime();
    sendFromRiskService(offset, new byte[] {1});
    sendFromRiskService(offset, new byte[] {1});
    sendFromRiskService(offset + 1, null);

    awaitStored(2);
    assertThat(stored())
        .extracting(StoredLetter::originalTopic, StoredLetter::errorType)
        .containsOnly(tuple(RISK_COMMANDS, "AssessmentException"));
    assertThat(stored().getLast().payload()).isNull();
  }

  @Test
  void reusedOffsetIsADifferentMessage() {
    long offset = System.nanoTime();
    sendFromRiskService(offset, 1_700_000_000_000L, new byte[] {1});
    sendFromRiskService(offset, 1_800_000_000_000L, new byte[] {2});

    awaitStored(2);
  }

  @Test
  void deadLetterWithoutOriginDoesNotBlockOthers() {
    kafka.send(deadLetter(RISK_COMMANDS), key, "unknown origin".getBytes());
    sendFromRiskService(System.nanoTime(), new byte[] {2});

    awaitStored(1);
  }
}
