package io.github.klebersonduarte.transferguard.accounts;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;

@SpringBootTest
@Import(PostgresTestConfiguration.class)
class DatabasePermissionsTest {

  @Autowired JdbcClient jdbc;

  @ParameterizedTest
  @ValueSource(
      strings = {
        "UPDATE ledger_entries SET amount_cents = 1",
        "DELETE FROM ledger_entries",
        "TRUNCATE ledger_entries",
        "DELETE FROM accounts",
        "UPDATE accounts SET owner_id = 'someone-else'",
        "UPDATE holds SET amount_cents = 1",
        "CREATE TABLE intruder (id INT)"
      })
  void runtimeUserCannotRewriteHistory(String statement) {
    assertThatThrownBy(() -> jdbc.sql(statement).update())
        .rootCause()
        .hasMessageContaining("permission denied");
  }

  @Test
  void serviceDoesNotConnectAsOwner() {
    assertThat(jdbc.sql("SELECT current_user").query(String.class).single())
        .isEqualTo("accounts_app");
  }
}
