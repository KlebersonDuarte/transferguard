package io.github.klebersonduarte.transferguard.transfers;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

record Transfer(
    UUID id,
    String customerId,
    String sourceAccountNumber,
    String destinationAccountNumber,
    long amountCents,
    TransferStatus status,
    List<String> reasonCodes,
    TransferStatus pendingOutcome,
    int attempts,
    Instant requestedAt,
    Instant updatedAt) {

  boolean matches(TransferOrder order) {
    return sourceAccountNumber.equals(order.sourceAccountNumber())
        && destinationAccountNumber.equals(order.destinationAccountNumber())
        && amountCents == order.amountCents();
  }
}
