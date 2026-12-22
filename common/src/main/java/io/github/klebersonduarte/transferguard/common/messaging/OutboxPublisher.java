package io.github.klebersonduarte.transferguard.common.messaging;

import io.micrometer.tracing.Span;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.kafka.KafkaException;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.TransactionException;
import org.springframework.transaction.support.TransactionOperations;

@Component
class OutboxPublisher {

  private static final Logger LOG = LoggerFactory.getLogger(OutboxPublisher.class);
  private static final int BATCH_SIZE = 100;
  private static final long PUBLISHER_LOCK = 7_301_001;

  private final JdbcClient jdbc;
  private final KafkaTemplate<String, byte[]> kafka;
  private final MissingTopics missingTopics;
  private final MessageTracing tracing;
  private final TransactionOperations transaction;

  private enum Progress {
    IDLE,
    PUBLISHED,
    BLOCKED
  }

  OutboxPublisher(
      JdbcClient jdbc,
      KafkaTemplate<String, byte[]> kafka,
      MissingTopics missingTopics,
      MessageTracing tracing,
      TransactionOperations transaction) {
    this.jdbc = jdbc;
    this.kafka = kafka;
    this.missingTopics = missingTopics;
    this.tracing = tracing;
    this.transaction = transaction;
  }

  @Scheduled(fixedDelayString = "${transferguard.outbox.interval}")
  void publishPending() {
    try {
      Progress progress;
      do {
        progress = transaction.execute(status -> publishBatch());
      } while (progress == Progress.PUBLISHED);
      if (progress == Progress.BLOCKED) {
        missingTopics.create();
      }
    } catch (DataAccessException | TransactionException e) {
      LOG.warn("Outbox waiting for the database: {}", e.getClass().getSimpleName());
    }
  }

  private Progress publishBatch() {
    if (!acquireLock()) {
      return Progress.IDLE;
    }
    List<PendingMessage> batch = nextMessageOfEachTransfer();
    List<Long> published = send(batch);
    markPublished(published);
    if (published.size() < batch.size()) {
      LOG.warn("Outbox waiting for Kafka: {} messages not sent", batch.size() - published.size());
      return Progress.BLOCKED;
    }
    return batch.isEmpty() ? Progress.IDLE : Progress.PUBLISHED;
  }

  private boolean acquireLock() {
    return jdbc.sql("SELECT pg_try_advisory_xact_lock(:lock)")
        .param("lock", PUBLISHER_LOCK)
        .query(Boolean.class)
        .single();
  }

  private List<PendingMessage> nextMessageOfEachTransfer() {
    return jdbc.sql(
            """
            SELECT id, topic, message_key, payload, trace_parent, created_at
            FROM (
                SELECT DISTINCT ON (message_key)
                    id, topic, message_key, payload, trace_parent, created_at
                FROM outbox
                WHERE published_at IS NULL
                ORDER BY message_key, id
            ) next
            ORDER BY id
            LIMIT :size
            """)
        .param("size", BATCH_SIZE)
        .query(PendingMessage.class)
        .list();
  }

  private List<Long> send(List<PendingMessage> batch) {
    List<CompletableFuture<Long>> sending = new ArrayList<>();
    Set<String> unavailable = new HashSet<>();
    for (PendingMessage message : batch) {
      if (unavailable.contains(message.topic())) {
        continue;
      }
      try {
        sending.add(send(message));
      } catch (KafkaException e) {
        unavailable.add(message.topic());
        LOG.warn(
            "Topic {} is unavailable: {}", message.topic(), e.getMostSpecificCause().getMessage());
      }
    }
    return sending.stream().map(CompletableFuture::join).filter(id -> id != null).toList();
  }

  private CompletableFuture<Long> send(PendingMessage message) {
    var kafkaMessage =
        new ProducerRecord<>(message.topic(), message.messageKey(), message.payload());
    Span span =
        tracing.startSend(kafkaMessage, message.traceParent(), message.createdAt().toInstant());
    return kafka
        .send(kafkaMessage)
        .thenApply(result -> {
          span.end();
          return message.id();
        })
        .exceptionally(failure -> null);
  }

  private void markPublished(List<Long> ids) {
    if (!ids.isEmpty()) {
      jdbc.sql("UPDATE outbox SET published_at = now() WHERE id IN (:ids)")
          .param("ids", ids)
          .update();
    }
  }

  private record PendingMessage(
      long id,
      String topic,
      String messageKey,
      byte[] payload,
      String traceParent,
      OffsetDateTime createdAt) {}
}
