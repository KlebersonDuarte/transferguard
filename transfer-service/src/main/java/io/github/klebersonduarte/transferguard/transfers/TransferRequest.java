package io.github.klebersonduarte.transferguard.transfers;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;

record TransferRequest(
    @NotNull @Pattern(regexp = ACCOUNT_NUMBER) String sourceAccountNumber,
    @NotNull @Pattern(regexp = ACCOUNT_NUMBER) String destinationAccountNumber,
    @NotNull @Positive Long amountCents) {

  private static final String ACCOUNT_NUMBER = "[0-9]{1,20}";

  boolean isToSameAccount() {
    return sourceAccountNumber.equals(destinationAccountNumber);
  }
}
