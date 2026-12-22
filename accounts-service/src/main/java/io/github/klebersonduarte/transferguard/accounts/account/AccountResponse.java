package io.github.klebersonduarte.transferguard.accounts.account;

record AccountResponse(
    String number,
    AccountStatus status,
    String currency,
    long balanceCents,
    long reservedCents,
    long availableCents) {

  static AccountResponse from(Account account) {
    return new AccountResponse(
        account.number(),
        account.status(),
        "BRL",
        account.balanceCents(),
        account.reservedCents(),
        account.availableCents());
  }
}
