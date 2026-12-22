package io.github.klebersonduarte.transferguard.transfers;

import static io.github.klebersonduarte.transferguard.common.messaging.Topics.ACCOUNTS_COMMANDS;
import static io.github.klebersonduarte.transferguard.common.messaging.Topics.ACCOUNTS_EVENTS;
import static io.github.klebersonduarte.transferguard.common.messaging.Topics.RISK_COMMANDS;
import static io.github.klebersonduarte.transferguard.common.messaging.Topics.deadLetter;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import io.github.klebersonduarte.transferguard.contracts.v1.AccountsCommand;
import io.github.klebersonduarte.transferguard.contracts.v1.AccountsCommand.CommandCase;
import io.github.klebersonduarte.transferguard.contracts.v1.AccountsEvent;
import io.github.klebersonduarte.transferguard.contracts.v1.FundsReleased;
import io.github.klebersonduarte.transferguard.contracts.v1.FundsReserved;
import io.github.klebersonduarte.transferguard.contracts.v1.ReservationRejected;
import io.github.klebersonduarte.transferguard.contracts.v1.RiskCommand;
import io.github.klebersonduarte.transferguard.contracts.v1.RiskDeclined;
import io.github.klebersonduarte.transferguard.contracts.v1.RiskEvent;
import java.time.Duration;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.testcontainers.kafka.KafkaContainer;

class TransferFlowTest extends FlowTest {

  @Autowired KafkaContainer broker;

  @Test
  void approvedTransferCompletes() throws Exception {
    send(reserved());
    expectStatus(TransferStatus.PENDING_RISK);
    send(approved());
    expectStatus(TransferStatus.SETTLING);
    send(settled());
    expectStatus(TransferStatus.COMPLETED);

    expectCommands(CommandCase.RESERVE_FUNDS, CommandCase.SETTLE_FUNDS);
    assertThat(history("toStatus"))
        .containsExactly("PENDING_RESERVATION", "PENDING_RISK", "SETTLING", "COMPLETED");
  }

  @Test
  void commandsCarryTheOriginalRequest() throws Exception {
    send(reserved());
    expectStatus(TransferStatus.PENDING_RISK);
    await()
        .atMost(Duration.ofSeconds(20))
        .until(() -> topics.read(RISK_COMMANDS, id.toString()).size() == 1);

    var reserve =
        AccountsCommand.parseFrom(topics.read(ACCOUNTS_COMMANDS, id.toString()).getFirst())
            .getReserveFunds();
    var assess =
        RiskCommand.parseFrom(topics.read(RISK_COMMANDS, id.toString()).getFirst())
            .getAssessTransfer();

    assertThat(reserve.getCustomerId()).isEqualTo(customer);
    assertThat(reserve.getSourceAccountNumber()).isEqualTo("100001");
    assertThat(reserve.getDestinationAccountNumber()).isEqualTo("100002");
    assertThat(reserve.getAmountCents()).isEqualTo(15_000);
    assertThat(assess.getSourceAccountNumber()).isEqualTo("100001");
    assertThat(assess.getAmountCents()).isEqualTo(15_000);
    assertThat(assess.getRequestedAt().getSeconds()).isPositive();
  }

  @Test
  void rejectedReservationDeclinesTheTransfer() throws Exception {
    send(
        accounts()
            .setReservationRejected(
                ReservationRejected.newBuilder().setReasonCode("INSUFFICIENT_FUNDS"))
            .build());

    expectStatus(TransferStatus.DECLINED);
    assertThat(history("reasonCodes[*]")).containsExactly("INSUFFICIENT_FUNDS");
    expectCommands(CommandCase.RESERVE_FUNDS);
  }

  @Test
  void riskRefusalReleasesTheMoneyBeforeDeclining() throws Exception {
    send(reserved());
    expectStatus(TransferStatus.PENDING_RISK);
    send(
        risk()
            .setRiskDeclined(
                RiskDeclined.newBuilder()
                    .addReasonCodes("AMOUNT_LIMIT_EXCEEDED")
                    .addReasonCodes("NIGHT_LIMIT_EXCEEDED"))
            .build());
    expectStatus(TransferStatus.RELEASING);
    send(accounts().setFundsReleased(FundsReleased.getDefaultInstance()).build());
    expectStatus(TransferStatus.DECLINED);

    expectCommands(CommandCase.RESERVE_FUNDS, CommandCase.RELEASE_FUNDS);
    getAs(customer, "/" + id)
        .andExpect(result ->
            assertThat(result.getResponse().getContentAsString())
                .contains("[\"AMOUNT_LIMIT_EXCEEDED\",\"NIGHT_LIMIT_EXCEEDED\"]"));
  }

  @Test
  void repeatedAndLateEventsChangeNothing() throws Exception {
    AccountsEvent reserved = reserved();
    send(settled());
    send(reserved);
    send(reserved);
    send(reserved());
    expectStatus(TransferStatus.PENDING_RISK);
    send(approved());
    send(approved());
    expectStatus(TransferStatus.SETTLING);
    send(settled());
    expectStatus(TransferStatus.COMPLETED);
    RiskEvent lateDecline =
        risk().setRiskDeclined(RiskDeclined.newBuilder().addReasonCodes("LATE")).build();
    AccountsEvent lateReservation = reserved();
    send(lateDecline);
    send(lateReservation);
    awaitProcessed(lateDecline.getMetadata());
    awaitProcessed(lateReservation.getMetadata());

    assertThat(history("toStatus"))
        .containsExactly("PENDING_RESERVATION", "PENDING_RISK", "SETTLING", "COMPLETED");
    expectCommands(CommandCase.RESERVE_FUNDS, CommandCase.SETTLE_FUNDS);
  }

  @Test
  void corruptedAndUnknownEventsDoNotBlockOthers() {
    byte[] garbage = "garbage".getBytes();
    kafka.send(ACCOUNTS_EVENTS, id.toString(), garbage);
    kafka.send(
        ACCOUNTS_EVENTS,
        id.toString(),
        AccountsEvent.newBuilder()
            .setMetadata(metadata().setTransferId(UUID.randomUUID().toString()))
            .setFundsReserved(FundsReserved.getDefaultInstance())
            .build()
            .toByteArray());
    send(reserved());

    expectStatus(TransferStatus.PENDING_RISK);
    assertThat(topics.read(deadLetter(ACCOUNTS_EVENTS), id.toString())).containsExactly(garbage);
  }

  @Test
  void requestsAreAcceptedWhileKafkaIsUnavailable() throws Exception {
    var docker = broker.getDockerClient();
    docker.pauseContainerCmd(broker.getContainerId()).exec();
    try {
      id = newTransfer();
      assertThat(currentStatus()).isEqualTo("PENDING_RESERVATION");
    } finally {
      docker.unpauseContainerCmd(broker.getContainerId()).exec();
    }

    expectCommands(CommandCase.RESERVE_FUNDS);
  }
}
