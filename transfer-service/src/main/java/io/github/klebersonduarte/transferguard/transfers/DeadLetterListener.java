package io.github.klebersonduarte.transferguard.transfers;

import io.github.klebersonduarte.transferguard.common.messaging.Topics;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.support.KafkaHeaders;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.messaging.handler.annotation.Payload;
import org.springframework.stereotype.Component;
import org.springframework.util.ClassUtils;

@Component
class DeadLetterListener {

  private final JdbcClient jdbc;

  DeadLetterListener(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @KafkaListener(
      topics = {
        Topics.ACCOUNTS_COMMANDS + Topics.DEAD_LETTER_SUFFIX,
        Topics.ACCOUNTS_EVENTS + Topics.DEAD_LETTER_SUFFIX,
        Topics.RISK_COMMANDS + Topics.DEAD_LETTER_SUFFIX,
        Topics.RISK_EVENTS + Topics.DEAD_LETTER_SUFFIX
      })
  void store(
      @Payload(required = false) byte[] payload,
      @Header(name = KafkaHeaders.RECEIVED_KEY, required = false) String key,
      @Header(KafkaHeaders.DLT_ORIGINAL_TOPIC) String topic,
      @Header(KafkaHeaders.DLT_ORIGINAL_PARTITION) int partition,
      @Header(KafkaHeaders.DLT_ORIGINAL_OFFSET) long offset,
      @Header(name = KafkaHeaders.DLT_ORIGINAL_TIMESTAMP, required = false) Long timestamp,
      @Header(KafkaHeaders.DLT_EXCEPTION_FQCN) String error,
      @Header(name = KafkaHeaders.DLT_EXCEPTION_CAUSE_FQCN, required = false) String cause) {
    jdbc.sql(
            """
            INSERT INTO dead_letters (id, original_topic, original_partition, original_offset,
                original_timestamp, message_key, payload, error_type)
            VALUES (:id, :topic, :partition, :offset, to_timestamp(:timestamp::float8 / 1000),
                :key, :payload, :error)
            ON CONFLICT DO NOTHING
            """)
        .param("id", UUID.randomUUID())
        .param("topic", topic)
        .param("partition", partition)
        .param("offset", offset)
        .param("timestamp", timestamp)
        .param("key", key)
        .param("payload", payload)
        .param("error", ClassUtils.getShortName(cause == null ? error : cause))
        .update();
  }
}
