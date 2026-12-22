package io.github.klebersonduarte.transferguard.accounts.hold;

import static io.github.klebersonduarte.transferguard.common.messaging.Topics.ACCOUNTS_COMMANDS;
import static io.github.klebersonduarte.transferguard.common.messaging.Topics.ACCOUNTS_EVENTS;

import io.github.klebersonduarte.transferguard.common.messaging.InboundMessage;
import io.github.klebersonduarte.transferguard.common.messaging.Inbox;
import io.github.klebersonduarte.transferguard.common.messaging.InvalidMessageException;
import io.github.klebersonduarte.transferguard.common.messaging.Outbox;
import io.github.klebersonduarte.transferguard.contracts.v1.AccountsCommand;
import io.github.klebersonduarte.transferguard.contracts.v1.AccountsEvent;
import io.github.klebersonduarte.transferguard.contracts.v1.FundsReleased;
import io.github.klebersonduarte.transferguard.contracts.v1.FundsReserved;
import io.github.klebersonduarte.transferguard.contracts.v1.FundsSettled;
import io.github.klebersonduarte.transferguard.contracts.v1.ReservationRejected;
import io.github.klebersonduarte.transferguard.contracts.v1.ReserveFunds;
import java.util.UUID;
import java.util.function.UnaryOperator;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
class AccountsCommandListener {

  private final HoldService holds;
  private final Inbox inbox;
  private final Outbox outbox;

  AccountsCommandListener(HoldService holds, Inbox inbox, Outbox outbox) {
    this.holds = holds;
    this.inbox = inbox;
    this.outbox = outbox;
  }

  @KafkaListener(topics = ACCOUNTS_COMMANDS)
  @Transactional
  public void handle(byte[] payload) {
    var message =
        InboundMessage.parse(payload, AccountsCommand.parser(), AccountsCommand::getMetadata);
    if (!inbox.isNew(message.id())) {
      return;
    }
    UUID transferId = message.transferId();
    AccountsCommand command = message.body();
    switch (command.getCommandCase()) {
      case RESERVE_FUNDS -> reserve(transferId, command.getReserveFunds());
      case SETTLE_FUNDS -> {
        holds.settle(transferId);
        answer(transferId, event -> event.setFundsSettled(FundsSettled.getDefaultInstance()));
      }
      case RELEASE_FUNDS -> {
        holds.release(transferId);
        answer(transferId, event -> event.setFundsReleased(FundsReleased.getDefaultInstance()));
      }
      case COMMAND_NOT_SET -> throw new InvalidMessageException("Command without content");
    }
  }

  private void reserve(UUID transferId, ReserveFunds request) {
    Hold hold =
        holds.reserve(
            new ReservationRequest(
                transferId,
                request.getCustomerId(),
                request.getSourceAccountNumber(),
                request.getDestinationAccountNumber(),
                request.getAmountCents()));
    switch (hold.status()) {
      case ACTIVE, SETTLED ->
          answer(transferId, event -> event.setFundsReserved(FundsReserved.getDefaultInstance()));
      case REJECTED ->
          answer(
              transferId,
              event ->
                  event.setReservationRejected(
                      ReservationRejected.newBuilder().setReasonCode(hold.reason().name())));
      case RELEASED -> {}
    }
  }

  private void answer(UUID transferId, UnaryOperator<AccountsEvent.Builder> content) {
    outbox.add(
        ACCOUNTS_EVENTS,
        transferId,
        metadata -> content.apply(AccountsEvent.newBuilder().setMetadata(metadata)).build());
  }
}
