package io.github.klebersonduarte.transferguard.common.messaging;

import org.apache.kafka.common.TopicPartition;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.kafka.core.KafkaTemplate;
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

  @Bean
  DefaultErrorHandler kafkaErrorHandler(KafkaTemplate<String, byte[]> kafka) {
    var recoverer =
        new DeadLetterPublishingRecoverer(
            kafka,
            (message, failure) -> new TopicPartition(Topics.deadLetter(message.topic()), -1));
    var handler = new DefaultErrorHandler(recoverer, new FixedBackOff(500, 2));
    handler.setBackOffFunction(
        (message, failure) -> isDatabaseOutage(failure) ? untilDatabaseReturns() : null);
    handler.addNotRetryableExceptions(InvalidMessageException.class);
    return handler;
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
