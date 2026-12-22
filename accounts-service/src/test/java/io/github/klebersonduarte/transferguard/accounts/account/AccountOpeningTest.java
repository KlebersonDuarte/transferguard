package io.github.klebersonduarte.transferguard.accounts.account;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.klebersonduarte.transferguard.accounts.IntegrationTest;
import org.junit.jupiter.api.Test;

class AccountOpeningTest extends IntegrationTest {

  @Test
  void openingDepositComesFromTheFundingAccount() {
    long fundingBefore = balance("000000");

    String number = openAccount("ana", 250_000);

    assertThat(balance(number)).isEqualTo(250_000);
    assertThat(balance("000000")).isEqualTo(fundingBefore - 250_000);
  }

  @Test
  void openingTheSameAccountAgainChangesNothing() {
    String number = openAccount("ana", 250_000);

    assertThat(accountOpening.open(number, "ana", 250_000)).isFalse();

    assertThat(balance(number)).isEqualTo(250_000);
  }

  @Test
  void accountMayStartEmpty() {
    assertThat(balance(openAccount("ana", 0))).isZero();
  }

  @Test
  void negativeOpeningBalanceIsRefused() {
    assertThatThrownBy(() -> accountOpening.open("999999", "ana", -1))
        .isInstanceOf(IllegalArgumentException.class);
  }
}
