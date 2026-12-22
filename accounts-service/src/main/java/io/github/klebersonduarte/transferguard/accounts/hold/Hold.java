package io.github.klebersonduarte.transferguard.accounts.hold;

import java.util.UUID;

/** Money set aside for one transfer. Accounts and amount are null when nothing was reserved. */
public record Hold(
    UUID transferId,
    UUID sourceAccountId,
    UUID destinationAccountId,
    Long amountCents,
    HoldStatus status,
    RejectionReason reason) {

  static Hold active(UUID transferId, UUID sourceId, UUID destinationId, long amountCents) {
    return new Hold(transferId, sourceId, destinationId, amountCents, HoldStatus.ACTIVE, null);
  }

  static Hold rejected(UUID transferId, RejectionReason reason) {
    return new Hold(transferId, null, null, null, HoldStatus.REJECTED, reason);
  }

  static Hold releasedBeforeReservation(UUID transferId) {
    return new Hold(transferId, null, null, null, HoldStatus.RELEASED, null);
  }

  Hold withStatus(HoldStatus newStatus) {
    return new Hold(
        transferId, sourceAccountId, destinationAccountId, amountCents, newStatus, reason);
  }
}
