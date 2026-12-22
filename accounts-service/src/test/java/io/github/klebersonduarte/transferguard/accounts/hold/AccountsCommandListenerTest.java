package io.github.klebersonduarte.transferguard.accounts.hold;

import static io.github.klebersonduarte.transferguard.common.messaging.Topics.ACCOUNTS_COMMANDS;
import static io.github.klebersonduarte.transferguard.common.messaging.Topics.ACCOUNTS_EVENTS;
import static io.github.klebersonduarte.transferguard.common.messaging.Topics.deadLetter;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import io.github.klebersonduarte.transferguard.accounts.IntegrationTest;
import io.github.klebersonduarte.transferguard.contracts.v1.AccountsCommand;
import io.github.klebersonduarte.transferguard.contracts.v1.AccountsEvent;
import io.github.klebersonduarte.transferguard.contracts.v1.AccountsEvent.EventCase;
import io.github.klebersonduarte.transferguard.contracts.v1.Metadata;
import io.github.klebersonduarte.transferguard.contracts.v1.ReleaseFunds;
import io.github.klebersonduarte.transferguard.contracts.v1.ReserveFunds;
import io.github.klebersonduarte.transferguard.contracts.v1.SettleFunds;
import io.github.klebersonduarte.transferguard.testsupport.TopicReader;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import org.apache.kafka.clients.admin.AdminClient;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.kafka.core.KafkaAdmin;
import org.springframework.kafka.core.KafkaTemplate;

class AccountsCommandListenerTest extends IntegrationTest {

  @Autowired KafkaTemplate<String, byte[]> kafka;
  @Autowired KafkaAdmin admin;
  @Autowired TopicReader topics;

  private final String transferId = UUID.randomUUID().toString();
  private String source;
  private String destination;

  @BeforeEach
  void openAccounts() {
    source = openAccount("ana", 10_000);
    destination = openAccount("bruno", 0);
  }

  private AccountsCommand.Builder command() {
    return AccountsCommand.newBuilder()
        .setMetadata(
            Metadata.newBuilder()
                .setMessageId(UUID.randomUUID().toString())
                .setTransferId(transferId));
  }

  private AccountsCommand reserve(long amountCents) {
    return command()
        .setReserveFunds(
            ReserveFunds.newBuilder()
                .setCustomerId("ana")
                .setSourceAccountNumber(source)
                .setDestinationAccountNumber(destination)
                .setAmountCents(amountCents))
        .build();
  }

  private AccountsCommand settle() {
    return command().setSettleFunds(SettleFunds.getDefaultInstance()).build();
  }

  private AccountsCommand release() {
    return command().setReleaseFunds(ReleaseFunds.getDefaultInstance()).build();
  }

  private void send(AccountsCommand command) {
    kafka.send(ACCOUNTS_COMMANDS, transferId, command.toByteArray());
  }

  private List<AccountsEvent> events() {
    return topics.read(ACCOUNTS_EVENTS, transferId).stream().map(this::parse).toList();
  }

  private AccountsEvent parse(byte[] payload) {
    try {
      return AccountsEvent.parseFrom(payload);
    } catch (Exception e) {
      throw new IllegalStateException(e);
    }
  }

  private void expectEvents(EventCase... expected) {
    await()
        .atMost(Duration.ofSeconds(30))
        .untilAsserted(() ->
            assertThat(events()).extracting(AccountsEvent::getEventCase).containsExactly(expected));
  }

  @Test
  void reservesAndSettles() {
    send(reserve(4_000));
    send(settle());

    expectEvents(EventCase.FUNDS_RESERVED, EventCase.FUNDS_SETTLED);
    assertThat(balance(source)).isEqualTo(6_000);
    assertThat(balance(destination)).isEqualTo(4_000);
  }

  @Test
  void reservesAndReleases() {
    send(reserve(4_000));
    send(release());

    expectEvents(EventCase.FUNDS_RESERVED, EventCase.FUNDS_RELEASED);
    assertThat(reserved(source)).isZero();
  }

  @Test
  void explainsARejection() {
    send(reserve(10_001));

    expectEvents(EventCase.RESERVATION_REJECTED);
    assertThat(events().getFirst().getReservationRejected().getReasonCode())
        .isEqualTo("INSUFFICIENT_FUNDS");
  }

  @Test
  void redeliveredMessageIsProcessedOnce() {
    AccountsCommand reserve = reserve(4_000);
    AccountsCommand settle = settle();
    send(reserve);
    send(reserve);
    send(settle);
    send(settle);
    send(reserve);
    send(settle());

    expectEvents(EventCase.FUNDS_RESERVED, EventCase.FUNDS_SETTLED, EventCase.FUNDS_SETTLED);
    assertThat(balance(destination)).isEqualTo(4_000);
  }

  @Test
  void lateReservationAfterReleaseHasNoAnswer() {
    send(release());
    send(reserve(4_000));
    send(release());

    expectEvents(EventCase.FUNDS_RELEASED, EventCase.FUNDS_RELEASED);
    assertThat(reserved(source)).isZero();
  }

  @Test
  void unusableMessagesGoToTheDeadLetterTopicWithoutBlockingOthers() {
    byte[] garbage = "not a protobuf message".getBytes();
    byte[] withoutCommand = command().build().toByteArray();
    byte[] withoutAmount = reserve(0).toByteArray();
    kafka.send(ACCOUNTS_COMMANDS, transferId, garbage);
    kafka.send(ACCOUNTS_COMMANDS, transferId, new byte[0]);
    kafka.send(ACCOUNTS_COMMANDS, transferId, withoutCommand);
    kafka.send(ACCOUNTS_COMMANDS, transferId, withoutAmount);
    send(settle());
    send(reserve(4_000));

    expectEvents(EventCase.FUNDS_RESERVED);
    assertThat(topics.read(deadLetter(ACCOUNTS_COMMANDS), transferId))
        .hasSize(5)
        .startsWith(garbage, new byte[0], withoutCommand, withoutAmount);
  }

  @Test
  void oversizedGarbageDoesNotBlockOthers() {
    kafka.send(ACCOUNTS_COMMANDS, transferId, new byte[1_047_000]);
    send(reserve(4_000));

    expectEvents(EventCase.FUNDS_RESERVED);
    assertThat(topics.read(deadLetter(ACCOUNTS_COMMANDS), transferId))
        .containsExactly((byte[]) null);
  }

  @Test
  void deletedDeadLetterTopicIsCreatedAgain() throws Exception {
    try (var client = AdminClient.create(admin.getConfigurationProperties())) {
      client.deleteTopics(List.of(deadLetter(ACCOUNTS_COMMANDS))).all().get();
    }
    kafka.send(ACCOUNTS_COMMANDS, transferId, new byte[] {1});
    send(reserve(4_000));

    expectEvents(EventCase.FUNDS_RESERVED);
    assertThat(topics.read(deadLetter(ACCOUNTS_COMMANDS), transferId)).hasSize(1);
  }
}
