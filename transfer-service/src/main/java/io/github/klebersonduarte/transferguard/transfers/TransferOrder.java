package io.github.klebersonduarte.transferguard.transfers;

record TransferOrder(
    String customerId,
    String idempotencyKey,
    String sourceAccountNumber,
    String destinationAccountNumber,
    long amountCents) {}
