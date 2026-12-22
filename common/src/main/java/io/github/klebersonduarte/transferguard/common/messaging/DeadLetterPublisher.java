package io.github.klebersonduarte.transferguard.common.messaging;

import java.util.stream.StreamSupport;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.header.Header;
import org.apache.kafka.common.header.Headers;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;

class DeadLetterPublisher extends DeadLetterPublishingRecoverer {

  private static final int MAX_FIELD_BYTES = 200_000;

  DeadLetterPublisher(KafkaTemplate<String, byte[]> kafka) {
    super(kafka, (message, failure) -> new TopicPartition(Topics.deadLetter(message.topic()), -1));
  }

  @Override
  protected ProducerRecord<Object, Object> createProducerRecord(
      ConsumerRecord<?, ?> message,
      TopicPartition destination,
      Headers headers,
      byte[] key,
      byte[] value) {
    return new ProducerRecord<>(
        destination.topic(),
        null,
        unlessTooLarge(message.key(), message.serializedKeySize()),
        unlessTooLarge(message.value(), message.serializedValueSize()),
        failureDetails(headers));
  }

  private static Object unlessTooLarge(Object field, int bytes) {
    return bytes > MAX_FIELD_BYTES ? null : field;
  }

  private static Iterable<Header> failureDetails(Headers headers) {
    return StreamSupport.stream(headers.spliterator(), false)
        .filter(header -> header.key().startsWith("kafka_dlt-"))
        .toList();
  }
}
