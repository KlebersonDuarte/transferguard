package io.github.klebersonduarte.transferguard.transfers;

enum TransferStatus {
  PENDING_RESERVATION,
  PENDING_RISK,
  SETTLING,
  RELEASING,
  COMPLETED,
  DECLINED,
  EXPIRED
}
