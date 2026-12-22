package io.github.klebersonduarte.transferguard.common.messaging;

import java.util.List;
import java.util.stream.Stream;
import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaAdmin.NewTopics;

public final class Topics {

  public static final String ACCOUNTS_COMMANDS = "accounts.commands";
  public static final String ACCOUNTS_EVENTS = "accounts.events";
  public static final String RISK_COMMANDS = "risk.commands";
  public static final String RISK_EVENTS = "risk.events";

  public static final List<String> ALL =
      List.of(ACCOUNTS_COMMANDS, ACCOUNTS_EVENTS, RISK_COMMANDS, RISK_EVENTS);

  public static final String DEAD_LETTER_SUFFIX = ".dlt";

  private static final int PARTITIONS = 3;

  private Topics() {}

  public static String deadLetter(String topic) {
    return topic + DEAD_LETTER_SUFFIX;
  }

  static boolean isDeadLetter(String topic) {
    return topic.endsWith(DEAD_LETTER_SUFFIX);
  }

  public static NewTopics withDeadLetters(String... names) {
    return new NewTopics(
        Stream.of(names)
            .flatMap(name -> Stream.of(name, deadLetter(name)))
            .map(name -> TopicBuilder.name(name).partitions(PARTITIONS).build())
            .toArray(NewTopic[]::new));
  }
}
