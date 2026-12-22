package io.github.klebersonduarte.transferguard.transfers;

import io.github.klebersonduarte.transferguard.common.messaging.InboundMessage;
import io.github.klebersonduarte.transferguard.common.messaging.Inbox;
import io.github.klebersonduarte.transferguard.common.messaging.Outbox;
import io.github.klebersonduarte.transferguard.common.messaging.Topics;
import io.github.klebersonduarte.transferguard.contracts.v1.RiskApproved;
import io.github.klebersonduarte.transferguard.contracts.v1.RiskCommand;
import io.github.klebersonduarte.transferguard.contracts.v1.RiskEvent;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@ConditionalOnBooleanProperty("transferguard.simulated-risk")
class SimulatedRisk {

  private final Inbox inbox;
  private final Outbox outbox;

  SimulatedRisk(Inbox inbox, Outbox outbox) {
    this.inbox = inbox;
    this.outbox = outbox;
  }

  @KafkaListener(topics = Topics.RISK_COMMANDS, groupId = "simulated-risk")
  @Transactional
  public void approve(byte[] payload) {
    var message = InboundMessage.parse(payload, RiskCommand.parser(), RiskCommand::getMetadata);
    if (inbox.isNew(message.id())) {
      outbox.add(
          Topics.RISK_EVENTS,
          message.transferId(),
          metadata ->
              RiskEvent.newBuilder()
                  .setMetadata(metadata)
                  .setRiskApproved(RiskApproved.getDefaultInstance())
                  .build());
    }
  }
}
