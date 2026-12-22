package io.github.klebersonduarte.transferguard.transfers;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

record TransferResponse(
    UUID id,
    String sourceAccountNumber,
    String destinationAccountNumber,
    long amountCents,
    String currency,
    TransferStatus status,
    List<String> reasonCodes,
    Instant requestedAt,
    Instant updatedAt) {

  static TransferResponse from(Transfer transfer) {
    return new TransferResponse(
        transfer.id(),
        transfer.sourceAccountNumber(),
        transfer.destinationAccountNumber(),
        transfer.amountCents(),
        "BRL",
        transfer.status(),
        transfer.reasonCodes(),
        transfer.requestedAt(),
        transfer.updatedAt());
  }
}
