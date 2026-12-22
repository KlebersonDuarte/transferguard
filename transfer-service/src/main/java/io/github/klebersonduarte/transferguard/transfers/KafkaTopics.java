package io.github.klebersonduarte.transferguard.transfers;

import io.github.klebersonduarte.transferguard.common.messaging.Topics;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.core.KafkaAdmin.NewTopics;

@Configuration(proxyBeanMethods = false)
class KafkaTopics {

  @Bean
  NewTopics topics() {
    return Topics.withDeadLetters(
        Topics.ACCOUNTS_COMMANDS, Topics.ACCOUNTS_EVENTS, Topics.RISK_COMMANDS, Topics.RISK_EVENTS);
  }
}
