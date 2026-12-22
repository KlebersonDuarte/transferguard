package io.github.klebersonduarte.transferguard.accounts.hold;

import java.util.UUID;

public record ReservationRequest(
    UUID transferId,
    String customerId,
    String sourceAccountNumber,
    String destinationAccountNumber,
    long amountCents) {

  public ReservationRequest {
    if (amountCents <= 0) {
      throw new IllegalArgumentException("The amount must be positive");
    }
  }
}
