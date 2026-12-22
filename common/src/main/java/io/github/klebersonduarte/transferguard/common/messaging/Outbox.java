package io.github.klebersonduarte.transferguard.common.messaging;

import com.google.protobuf.MessageLite;
import com.google.protobuf.util.Timestamps;
import io.github.klebersonduarte.transferguard.contracts.v1.Metadata;
import java.time.Instant;
import java.util.UUID;
import java.util.function.Function;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Component
public class Outbox {

  private final JdbcClient jdbc;
  private final MessageTracing tracing;

  Outbox(JdbcClient jdbc, MessageTracing tracing) {
    this.jdbc = jdbc;
    this.tracing = tracing;
  }

  public boolean hasUnsent(UUID transferId) {
    return jdbc.sql(
            "SELECT EXISTS (SELECT FROM outbox WHERE message_key = :key AND published_at IS NULL)")
        .param("key", transferId.toString())
        .query(Boolean.class)
        .single();
  }

  long countUnsent() {
    return jdbc.sql("SELECT count(*) FROM outbox WHERE published_at IS NULL")
        .query(Long.class)
        .single();
  }

  @Transactional(propagation = Propagation.MANDATORY)
  public void add(String topic, UUID transferId, Function<Metadata, MessageLite> message) {
    UUID messageId = UUID.randomUUID();
    Metadata metadata =
        Metadata.newBuilder()
            .setMessageId(messageId.toString())
            .setTransferId(transferId.toString())
            .setOccurredAt(Timestamps.fromMillis(Instant.now().toEpochMilli()))
            .build();
    insert(messageId, topic, transferId.toString(), message.apply(metadata).toByteArray());
  }

  @Transactional(propagation = Propagation.MANDATORY)
  public void resend(UUID messageId, String topic, String key, byte[] payload) {
    insert(messageId, topic, key, payload);
  }

  private void insert(UUID messageId, String topic, String key, byte[] payload) {
    jdbc.sql(
            """
            INSERT INTO outbox (message_id, topic, message_key, payload, trace_parent)
            VALUES (:messageId, :topic, :key, :payload, :traceParent)
            """)
        .param("messageId", messageId)
        .param("topic", topic)
        .param("key", key)
        .param("payload", payload)
        .param("traceParent", tracing.currentTraceParent())
        .update();
  }
}
