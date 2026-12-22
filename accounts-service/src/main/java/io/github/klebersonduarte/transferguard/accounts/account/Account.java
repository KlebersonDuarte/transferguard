package io.github.klebersonduarte.transferguard.accounts.account;

import java.util.UUID;

public record Account(
    UUID id, String number, AccountStatus status, long balanceCents, long reservedCents) {

  public long availableCents() {
    return balanceCents - reservedCents;
  }

  public boolean isActive() {
    return status == AccountStatus.ACTIVE;
  }
}
