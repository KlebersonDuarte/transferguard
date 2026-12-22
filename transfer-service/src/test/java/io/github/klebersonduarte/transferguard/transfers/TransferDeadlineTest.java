package io.github.klebersonduarte.transferguard.transfers;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import io.github.klebersonduarte.transferguard.contracts.v1.AccountsCommand.CommandCase;
import io.github.klebersonduarte.transferguard.contracts.v1.FundsReleased;
import io.github.klebersonduarte.transferguard.contracts.v1.RiskEvent;
import io.github.klebersonduarte.transferguard.testsupport.Concurrently;
import java.time.Duration;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class TransferDeadlineTest extends FlowTest {

  @Autowired TransferService service;

  private void makeOverdue(UUID transferId) {
    jdbc.sql("UPDATE transfers SET due_at = now() WHERE id = ?").param(transferId).update();
  }

  private long secondsUntilDue() {
    return jdbc.sql(
            "SELECT round(extract(epoch FROM due_at - updated_at)) FROM transfers WHERE id = ?")
        .param(id)
        .query(Long.class)
        .single();
  }

  private void awaitAttempts(int expected) {
    await()
        .atMost(Duration.ofSeconds(20))
        .until(() ->
            jdbc.sql("SELECT attempts FROM transfers WHERE id = ?")
                    .param(id)
                    .query(Integer.class)
                    .single()
                == expected);
  }

  private void sendReleased() {
    send(accounts().setFundsReleased(FundsReleased.getDefaultInstance()).build());
  }

  @Test
  void eachWaitingStepHasThirtySeconds() {
    assertThat(secondsUntilDue()).isEqualTo(30);
    send(reserved());
    expectStatus(TransferStatus.PENDING_RISK);
    assertThat(secondsUntilDue()).isEqualTo(30);
  }

  @Test
  void missingReservationAnswerExpiresTheTransfer() throws Exception {
    makeOverdue(id);
    expectStatus(TransferStatus.RELEASING);
    send(reserved());
    sendReleased();
    expectStatus(TransferStatus.EXPIRED);

    assertThat(history("toStatus")).containsExactly("PENDING_RESERVATION", "RELEASING", "EXPIRED");
    assertThat(history("reasonCodes[*]")).containsOnly("PROCESSING_TIMEOUT");
    expectCommands(CommandCase.RESERVE_FUNDS, CommandCase.RELEASE_FUNDS);
  }

  @Test
  void lateApprovalDoesNotReviveAnExpiredTransfer() throws Exception {
    send(reserved());
    expectStatus(TransferStatus.PENDING_RISK);
    makeOverdue(id);
    expectStatus(TransferStatus.RELEASING);
    RiskEvent whileReleasing = approved();
    send(whileReleasing);
    awaitProcessed(whileReleasing.getMetadata());
    sendReleased();
    expectStatus(TransferStatus.EXPIRED);
    RiskEvent afterExpiration = approved();
    send(afterExpiration);
    awaitProcessed(afterExpiration.getMetadata());

    assertThat(history("toStatus"))
        .containsExactly("PENDING_RESERVATION", "PENDING_RISK", "RELEASING", "EXPIRED");
    expectCommands(CommandCase.RESERVE_FUNDS, CommandCase.RELEASE_FUNDS);
  }

  @Test
  void settlementIsRepeatedUntilItIsAnswered() throws Exception {
    send(reserved());
    expectStatus(TransferStatus.PENDING_RISK);
    send(approved());
    expectStatus(TransferStatus.SETTLING);
    makeOverdue(id);
    awaitAttempts(1);
    makeOverdue(id);
    awaitAttempts(2);
    assertThat(currentStatus()).isEqualTo("SETTLING");
    send(settled());
    expectStatus(TransferStatus.COMPLETED);

    expectCommands(
        CommandCase.RESERVE_FUNDS,
        CommandCase.SETTLE_FUNDS,
        CommandCase.SETTLE_FUNDS,
        CommandCase.SETTLE_FUNDS);
  }

  @Test
  void releaseIsRepeatedUntilItIsAnswered() {
    makeOverdue(id);
    expectStatus(TransferStatus.RELEASING);
    makeOverdue(id);
    awaitAttempts(1);
    sendReleased();
    expectStatus(TransferStatus.EXPIRED);

    expectCommands(CommandCase.RESERVE_FUNDS, CommandCase.RELEASE_FUNDS, CommandCase.RELEASE_FUNDS);
  }

  @Test
  void approvalAndDeadlineTogetherProduceOneCommand() throws Exception {
    Concurrently.run(
        30,
        i ->
            () -> {
              UUID transferId = newTransfer();
              service.fundsReserved(transferId);
              makeOverdue(transferId);
              service.riskApproved(transferId);
              return transferId;
            });

    var commandsPerTransfer =
        jdbc.sql(
                """
                SELECT count(DISTINCT o.id)
                FROM transfers t
                JOIN outbox o ON o.message_key = t.id::text AND o.topic = 'accounts.commands'
                WHERE t.customer_id = ? AND t.id <> ?
                GROUP BY t.id
                """)
            .param(customer)
            .param(id)
            .query(Long.class)
            .list();
    assertThat(commandsPerTransfer).hasSize(30).containsOnly(2L);
  }
}
