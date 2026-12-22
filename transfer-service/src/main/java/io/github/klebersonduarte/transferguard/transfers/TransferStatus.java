package io.github.klebersonduarte.transferguard.transfers;

enum TransferStatus {
  PENDING_RESERVATION,
  PENDING_RISK,
  SETTLING,
  RELEASING,
  COMPLETED,
  DECLINED,
  EXPIRED;

  boolean isFinal() {
    return this == COMPLETED || this == DECLINED || this == EXPIRED;
  }
}
