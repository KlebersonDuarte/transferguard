package io.github.klebersonduarte.transferguard.common.messaging;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.core.KafkaAdmin;
import org.springframework.stereotype.Component;

@Component
class MissingTopics {

  private static final Logger LOG = LoggerFactory.getLogger(MissingTopics.class);

  private final KafkaAdmin admin;

  MissingTopics(KafkaAdmin admin) {
    this.admin = admin;
  }

  void create() {
    try {
      admin.initialize();
    } catch (IllegalStateException e) {
      LOG.warn("Topics not checked, Kafka is unavailable");
    }
  }
}
