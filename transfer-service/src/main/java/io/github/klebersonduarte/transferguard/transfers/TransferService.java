package io.github.klebersonduarte.transferguard.transfers;

import static io.github.klebersonduarte.transferguard.common.messaging.Topics.ACCOUNTS_COMMANDS;
import static io.github.klebersonduarte.transferguard.common.messaging.Topics.RISK_COMMANDS;

import com.google.protobuf.Timestamp;
import io.github.klebersonduarte.transferguard.common.messaging.Outbox;
import io.github.klebersonduarte.transferguard.common.web.ApiException;
import io.github.klebersonduarte.transferguard.contracts.v1.AccountsCommand;
import io.github.klebersonduarte.transferguard.contracts.v1.AssessTransfer;
import io.github.klebersonduarte.transferguard.contracts.v1.ReleaseFunds;
import io.github.klebersonduarte.transferguard.contracts.v1.ReserveFunds;
import io.github.klebersonduarte.transferguard.contracts.v1.RiskCommand;
import io.github.klebersonduarte.transferguard.contracts.v1.SettleFunds;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class TransferService {

  private static final Logger LOG = LoggerFactory.getLogger(TransferService.class);

  private final TransferRepository transfers;
  private final Outbox outbox;
  private final TransferTimings timings;
  private final ApplicationEventPublisher events;

  TransferService(
      TransferRepository transfers,
      Outbox outbox,
      TransferTimings timings,
      ApplicationEventPublisher events) {
    this.transfers = transfers;
    this.outbox = outbox;
    this.timings = timings;
    this.events = events;
  }

  record Submission(Transfer transfer, boolean isNew) {}

  @Transactional
  public Submission submit(TransferOrder order) {
    Optional<Transfer> created = transfers.insert(order, timings.answerDeadline());
    if (created.isPresent()) {
      start(created.get());
      return new Submission(created.get(), true);
    }
    Transfer original = transfers.getByKey(order.customerId(), order.idempotencyKey());
    if (!original.matches(order)) {
      throw new ApiException(
          HttpStatus.CONFLICT,
          "IDEMPOTENCY_CONFLICT",
          "The idempotency key was already used with different content.");
    }
    return new Submission(original, false);
  }

  @Transactional
  public void fundsReserved(UUID id) {
    advance(
        id,
        TransferStatus.PENDING_RESERVATION,
        transfer -> {
          change(transfer, TransferStatus.PENDING_RISK, List.of(), timings.answerDeadline());
          requestAssessment(transfer);
        });
  }

  @Transactional
  public void reservationRejected(UUID id, String reasonCode) {
    advance(
        id,
        TransferStatus.PENDING_RESERVATION,
        transfer -> finish(transfer, TransferStatus.DECLINED, List.of(reasonCode)));
  }

  @Transactional
  public void riskApproved(UUID id) {
    advance(
        id,
        TransferStatus.PENDING_RISK,
        transfer -> {
          change(transfer, TransferStatus.SETTLING, List.of(), timings.retryAfter(0));
          requestSettlement(id);
        });
  }

  @Transactional
  public void riskDeclined(UUID id, List<String> reasonCodes) {
    advance(
        id,
        TransferStatus.PENDING_RISK,
        transfer -> release(transfer, TransferStatus.DECLINED, reasonCodes));
  }

  @Transactional
  public void fundsSettled(UUID id) {
    advance(
        id,
        TransferStatus.SETTLING,
        transfer -> finish(transfer, TransferStatus.COMPLETED, List.of()));
  }

  @Transactional
  public void fundsReleased(UUID id) {
    advance(
        id,
        TransferStatus.RELEASING,
        transfer -> finish(transfer, transfer.pendingOutcome(), transfer.reasonCodes()));
  }

  @Transactional
  public int handleOverdue(int limit) {
    List<Transfer> overdue = transfers.lockOverdue(limit);
    overdue.forEach(this::handleOverdue);
    return overdue.size();
  }

  private void handleOverdue(Transfer transfer) {
    switch (transfer.status()) {
      case PENDING_RESERVATION, PENDING_RISK ->
          release(transfer, TransferStatus.EXPIRED, List.of("PROCESSING_TIMEOUT"));
      case SETTLING -> {
        repeat(transfer, this::requestSettlement);
      }
      case RELEASING -> {
        repeat(transfer, this::requestRelease);
      }
      case COMPLETED, DECLINED, EXPIRED ->
          throw new IllegalStateException("Finished transfers have no deadline");
    }
  }

  private void repeat(Transfer transfer, Consumer<UUID> command) {
    transfers.scheduleRetry(transfer.id(), timings.retryAfter(transfer.attempts() + 1));
    if (outbox.hasUnsent(transfer.id())) {
      return;
    }
    LOG.warn("Repeating {} for transfer {}", transfer.status(), transfer.id());
    command.accept(transfer.id());
  }

  private void release(Transfer transfer, TransferStatus outcome, List<String> reasonCodes) {
    move(transfer, TransferStatus.RELEASING, outcome, reasonCodes, timings.retryAfter(0));
    requestRelease(transfer.id());
  }

  private void start(Transfer transfer) {
    transfers.recordStep(transfer.id(), null, transfer.status(), List.of());
    outbox.add(
        ACCOUNTS_COMMANDS,
        transfer.id(),
        metadata ->
            AccountsCommand.newBuilder()
                .setMetadata(metadata)
                .setReserveFunds(
                    ReserveFunds.newBuilder()
                        .setCustomerId(transfer.customerId())
                        .setSourceAccountNumber(transfer.sourceAccountNumber())
                        .setDestinationAccountNumber(transfer.destinationAccountNumber())
                        .setAmountCents(transfer.amountCents()))
                .build());
  }

  private void requestSettlement(UUID id) {
    outbox.add(
        ACCOUNTS_COMMANDS,
        id,
        metadata ->
            AccountsCommand.newBuilder()
                .setMetadata(metadata)
                .setSettleFunds(SettleFunds.getDefaultInstance())
                .build());
  }

  private void requestRelease(UUID id) {
    outbox.add(
        ACCOUNTS_COMMANDS,
        id,
        metadata ->
            AccountsCommand.newBuilder()
                .setMetadata(metadata)
                .setReleaseFunds(ReleaseFunds.getDefaultInstance())
                .build());
  }

  private void requestAssessment(Transfer transfer) {
    outbox.add(
        RISK_COMMANDS,
        transfer.id(),
        metadata ->
            RiskCommand.newBuilder()
                .setMetadata(metadata)
                .setAssessTransfer(
                    AssessTransfer.newBuilder()
                        .setSourceAccountNumber(transfer.sourceAccountNumber())
                        .setAmountCents(transfer.amountCents())
                        .setRequestedAt(
                            Timestamp.newBuilder()
                                .setSeconds(transfer.requestedAt().getEpochSecond())
                                .setNanos(transfer.requestedAt().getNano())))
                .build());
  }

  private void advance(UUID id, TransferStatus expected, Consumer<Transfer> step) {
    transfers
        .lock(id)
        .filter(transfer -> transfer.status() == expected)
        .ifPresentOrElse(
            step,
            () -> LOG.info("Ignored an event for transfer {}, which is not {}", id, expected));
  }

  private void change(
      Transfer transfer, TransferStatus status, List<String> reasonCodes, Duration dueIn) {
    move(transfer, status, null, reasonCodes, dueIn);
  }

  private void finish(Transfer transfer, TransferStatus status, List<String> reasonCodes) {
    move(transfer, status, null, reasonCodes, null);
    events.publishEvent(new TransferFinished(status, transfer.requestedAt()));
  }

  private void move(
      Transfer transfer,
      TransferStatus status,
      TransferStatus pendingOutcome,
      List<String> reasonCodes,
      Duration dueIn) {
    transfers.changeStatus(transfer.id(), status, pendingOutcome, reasonCodes, dueIn);
    transfers.recordStep(transfer.id(), transfer.status(), status, reasonCodes);
    events.publishEvent(new TransferChanged(transfer.id()));
  }
}
