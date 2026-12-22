package io.github.klebersonduarte.transferguard.transfers;

import io.github.klebersonduarte.transferguard.common.messaging.InboundMessage;
import io.github.klebersonduarte.transferguard.common.messaging.Inbox;
import io.github.klebersonduarte.transferguard.common.messaging.InvalidMessageException;
import io.github.klebersonduarte.transferguard.common.messaging.Topics;
import io.github.klebersonduarte.transferguard.contracts.v1.AccountsEvent;
import io.github.klebersonduarte.transferguard.contracts.v1.RiskEvent;
import java.util.UUID;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
class TransferEventListener {

  private final TransferService transfers;
  private final Inbox inbox;

  TransferEventListener(TransferService transfers, Inbox inbox) {
    this.transfers = transfers;
    this.inbox = inbox;
  }

  @KafkaListener(topics = Topics.ACCOUNTS_EVENTS)
  @Transactional
  public void handleAccounts(byte[] payload) {
    var message = InboundMessage.parse(payload, AccountsEvent.parser(), AccountsEvent::getMetadata);
    if (!inbox.isNew(message.id())) {
      return;
    }
    UUID id = message.transferId();
    AccountsEvent event = message.body();
    switch (event.getEventCase()) {
      case FUNDS_RESERVED -> transfers.fundsReserved(id);
      case RESERVATION_REJECTED ->
          transfers.reservationRejected(id, event.getReservationRejected().getReasonCode());
      case FUNDS_SETTLED -> transfers.fundsSettled(id);
      case FUNDS_RELEASED -> transfers.fundsReleased(id);
      case EVENT_NOT_SET -> throw new InvalidMessageException("Event without content");
    }
  }

  @KafkaListener(topics = Topics.RISK_EVENTS)
  @Transactional
  public void handleRisk(byte[] payload) {
    var message = InboundMessage.parse(payload, RiskEvent.parser(), RiskEvent::getMetadata);
    if (!inbox.isNew(message.id())) {
      return;
    }
    UUID id = message.transferId();
    RiskEvent event = message.body();
    switch (event.getEventCase()) {
      case RISK_APPROVED -> transfers.riskApproved(id);
      case RISK_DECLINED ->
          transfers.riskDeclined(id, event.getRiskDeclined().getReasonCodesList());
      case EVENT_NOT_SET -> throw new InvalidMessageException("Event without content");
    }
  }
}
