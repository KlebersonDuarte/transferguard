package io.github.klebersonduarte.transferguard.accounts;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.klebersonduarte.transferguard.testsupport.TestInfrastructure;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

class DatabasePermissionsTest extends IntegrationTest {

  @Value("${spring.datasource.url}")
  String url;

  @ParameterizedTest
  @ValueSource(
      strings = {
        "UPDATE ledger_entries SET amount_cents = 1",
        "DELETE FROM ledger_entries",
        "TRUNCATE ledger_entries",
        "DELETE FROM accounts",
        "UPDATE accounts SET owner_id = 'someone-else'",
        "UPDATE holds SET amount_cents = 1",
        "UPDATE outbox SET payload = ''",
        "DELETE FROM processed_messages",
        "CREATE TABLE intruder (id INT)"
      })
  void runtimeUserCannotRewriteHistory(String statement) {
    assertThatThrownBy(() -> jdbc.sql(statement).update())
        .rootCause()
        .hasMessageContaining("permission denied");
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "SELECT owner_id FROM accounts",
        "SELECT payload FROM outbox",
        "UPDATE accounts SET balance_cents = 1",
        "DELETE FROM ledger_entries"
      })
  void auditorReadsOnlyWhatItCompares(String statement) {
    var auditor =
        JdbcClient.create(
            new DriverManagerDataSource(url, "auditor", TestInfrastructure.AUDITOR_PASSWORD));

    assertThat(auditor.sql("SELECT count(balance_cents) FROM accounts").query(Long.class).single())
        .isPositive();
    assertThatThrownBy(() -> auditor.sql(statement).query().listOfRows())
        .rootCause()
        .hasMessageContaining("permission denied");
  }

  @Test
  void serviceDoesNotConnectAsOwner() {
    assertThat(jdbc.sql("SELECT current_user").query(String.class).single())
        .isEqualTo("accounts_app");
  }
}
