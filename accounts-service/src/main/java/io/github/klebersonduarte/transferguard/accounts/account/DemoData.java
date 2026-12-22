package io.github.klebersonduarte.transferguard.accounts.account;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnBooleanProperty("transferguard.demo-data")
class DemoData implements ApplicationRunner {

  private final AccountOpening accountOpening;

  DemoData(AccountOpening accountOpening) {
    this.accountOpening = accountOpening;
  }

  @Override
  public void run(ApplicationArguments arguments) {
    accountOpening.open("100001", "ana", 250_000);
    accountOpening.open("100002", "bruno", 80_000);
    accountOpening.open("100003", "carla", 0);
    accountOpening.open("100004", "diego", 2_000_000);
  }
}
