package io.github.klebersonduarte.transferguard.accounts.account;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.klebersonduarte.transferguard.accounts.IntegrationTest;
import org.junit.jupiter.api.Test;

class DemoDataTest extends IntegrationTest {

  @Test
  void restartingKeepsTheDemonstrationAccounts() {
    var demoData = new DemoData(accountOpening);

    demoData.run(null);
    demoData.run(null);

    assertThat(balance("100001")).isEqualTo(250_000);
    assertThat(balance("100002")).isEqualTo(80_000);
  }
}
