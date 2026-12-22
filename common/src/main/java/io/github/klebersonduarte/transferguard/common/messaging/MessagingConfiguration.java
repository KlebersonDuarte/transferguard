package io.github.klebersonduarte.transferguard.common.messaging;

import org.apache.kafka.common.TopicPartition;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.ConsumerRecordRecoverer;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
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
  DefaultErrorHandler kafkaErrorHandler(KafkaTemplate<String, byte[]> kafka) {
    var publisher =
        new DeadLetterPublishingRecoverer(
            kafka,
            (message, failure) -> new TopicPartition(Topics.deadLetter(message.topic()), -1));
    var handler = new DefaultErrorHandler(recoverWith(publisher), new FixedBackOff(500, 2));
    handler.setBackOffFunction(
        (message, failure) -> isDatabaseOutage(failure) ? untilDatabaseReturns() : null);
    handler.addNotRetryableExceptions(InvalidMessageException.class);
    return handler;
  }

  private static ConsumerRecordRecoverer recoverWith(DeadLetterPublishingRecoverer publisher) {
    return (message, failure) -> {
      if (Topics.isDeadLetter(message.topic())) {
        LOG.error("Dead letter not stored, it remains in {}", message, failure);
      } else {
        publisher.accept(message, failure);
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
