package io.github.klebersonduarte.transferguard.common.messaging;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.binder.MeterBinder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.kafka.KafkaException;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.ConsumerRecordRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.transaction.TransactionException;
import org.springframework.util.backoff.BackOff;
import org.springframework.util.backoff.ExponentialBackOff;
import org.springframework.util.backoff.FixedBackOff;

@Configuration(proxyBeanMethods = false)
@EnableScheduling
class MessagingConfiguration {

  private static final Logger LOG = LoggerFactory.getLogger(MessagingConfiguration.class);

  @Bean
  DefaultErrorHandler kafkaErrorHandler(
      KafkaTemplate<String, byte[]> kafka, MissingTopics missingTopics) {
    var handler =
        new DefaultErrorHandler(
            recoverWith(new DeadLetterPublisher(kafka), missingTopics), new FixedBackOff(500, 2));
    handler.setBackOffFunction(
        (message, failure) -> isDatabaseOutage(failure) ? untilDatabaseReturns() : null);
    handler.addNotRetryableExceptions(InvalidMessageException.class);
    return handler;
  }

  @Bean
  MeterBinder outboxMetrics(Outbox outbox) {
    return registry ->
        Gauge.builder("transferguard.outbox.waiting", outbox, Outbox::countUnsent)
            .description("Messages saved and not yet confirmed by Kafka")
            .register(registry);
  }

  private static ConsumerRecordRecoverer recoverWith(
      DeadLetterPublisher publisher, MissingTopics missingTopics) {
    return (message, failure) -> {
      if (Topics.isDeadLetter(message.topic())) {
        LOG.error("Dead letter not stored, it remains in {}", message, failure);
        return;
      }
      try {
        publisher.accept(message, failure);
      } catch (KafkaException e) {
        missingTopics.create();
        throw e;
      }
    };
  }

  private static BackOff untilDatabaseReturns() {
    var backOff = new ExponentialBackOff(500, 2);
    backOff.setMaxInterval(5_000);
    return backOff;
  }

  private static boolean isDatabaseOutage(Throwable failure) {
    for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
      if (cause instanceof TransactionException
          || cause instanceof TransientDataAccessException
          || cause instanceof DataAccessResourceFailureException) {
        return true;
      }
    }
    return false;
  }
}
