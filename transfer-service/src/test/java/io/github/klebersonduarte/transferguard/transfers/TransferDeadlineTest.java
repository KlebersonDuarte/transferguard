package io.github.klebersonduarte.transferguard.transfers;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import io.github.klebersonduarte.transferguard.common.messaging.Outbox;
import io.github.klebersonduarte.transferguard.contracts.v1.AccountsCommand.CommandCase;
import io.github.klebersonduarte.transferguard.contracts.v1.FundsReleased;
import io.github.klebersonduarte.transferguard.contracts.v1.RiskEvent;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.support.TransactionOperations;

class TransferDeadlineTest extends FlowTest {

  @Autowired TransferService service;
  @Autowired Outbox outbox;
  @Autowired TransactionOperations transaction;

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

  private void awaitCommandSent() {
    await().atMost(Duration.ofSeconds(20)).until(() -> !outbox.hasUnsent(id));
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
    awaitCommandSent();
    makeOverdue(id);
    awaitAttempts(1);
    awaitCommandSent();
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
    awaitCommandSent();
    makeOverdue(id);
    awaitAttempts(1);
    sendReleased();
    expectStatus(TransferStatus.EXPIRED);

    expectCommands(CommandCase.RESERVE_FUNDS, CommandCase.RELEASE_FUNDS, CommandCase.RELEASE_FUNDS);
  }

  @Test
  void approvalThatArrivesDuringTheExpirationIsIgnored() throws Exception {
    service.fundsReserved(id);
    try (var executor = Executors.newSingleThreadExecutor()) {
      AtomicReference<Future<?>> approval = new AtomicReference<>();
      transaction.executeWithoutResult(status -> {
        makeOverdue(id);
        service.handleOverdue(100);
        approval.set(executor.submit(() -> service.riskApproved(id)));
        await().atMost(Duration.ofSeconds(10)).until(this::someoneWaitsForALock);
      });
      approval.get().get(10, TimeUnit.SECONDS);
    }

    assertThat(history("toStatus"))
        .containsExactly("PENDING_RESERVATION", "PENDING_RISK", "RELEASING");
    expectCommands(CommandCase.RESERVE_FUNDS, CommandCase.RELEASE_FUNDS);
  }

  private boolean someoneWaitsForALock() {
    return jdbc.sql("SELECT EXISTS (SELECT FROM pg_locks WHERE NOT granted)")
        .query(Boolean.class)
        .single();
  }

  @Test
  void commandWaitingInTheOutboxIsNotRepeated() {
    Long waiting =
        transaction.execute(status -> {
          UUID transferId = uncheckedNewTransfer();
          for (int i = 0; i < 4; i++) {
            makeOverdue(transferId);
            service.handleOverdue(100);
          }
          return jdbc.sql("SELECT count(*) FROM outbox WHERE message_key = ?")
              .param(transferId.toString())
              .query(Long.class)
              .single();
        });

    assertThat(waiting).isEqualTo(2);
  }

  private UUID uncheckedNewTransfer() {
    try {
      return newTransfer();
    } catch (Exception e) {
      throw new IllegalStateException(e);
    }
  }
}
