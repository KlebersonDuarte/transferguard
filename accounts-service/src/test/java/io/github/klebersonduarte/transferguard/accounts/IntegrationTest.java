package io.github.klebersonduarte.transferguard.accounts;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.klebersonduarte.transferguard.accounts.account.AccountOpening;
import io.github.klebersonduarte.transferguard.testsupport.TestInfrastructure;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.micrometer.tracing.test.autoconfigure.AutoConfigureTracing;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.simple.JdbcClient;

@SpringBootTest
@AutoConfigureTracing
@AutoConfigureMockMvc
@Import(TestInfrastructure.class)
public abstract class IntegrationTest {

  private static final AtomicInteger SEQUENCE = new AtomicInteger(500_000);

  @Autowired protected JdbcClient jdbc;
  @Autowired protected AccountOpening accountOpening;
  @Autowired private Environment environment;

  protected String openAccount(String ownerId, long balanceCents) {
    String number = String.valueOf(SEQUENCE.incrementAndGet());
    accountOpening.open(number, ownerId, balanceCents);
    return number;
  }

  protected void block(String number) {
    try (Connection connection =
            DriverManager.getConnection(
                environment.getRequiredProperty("spring.datasource.url"),
                "accounts_owner",
                TestInfrastructure.OWNER_PASSWORD);
        var statement =
            connection.prepareStatement(
                "UPDATE accounts SET status = 'BLOCKED' WHERE number = ?")) {
      statement.setString(1, number);
      assertThat(statement.executeUpdate()).isOne();
    } catch (SQLException e) {
      throw new IllegalStateException(e);
    }
  }

  protected long balance(String number) {
    return amount("balance_cents", number);
  }

  protected long reserved(String number) {
    return amount("reserved_cents", number);
  }

  private long amount(String column, String number) {
    return jdbc.sql("SELECT " + column + " FROM accounts WHERE number = ?")
        .param(number)
        .query(Long.class)
        .single();
  }

  private long count(String sql) {
    return jdbc.sql(sql).query(Long.class).single();
  }

  @AfterEach
  void booksBalance() {
    assertThat(
            count(
                "SELECT count(*) FROM (SELECT posting_id FROM ledger_entries GROUP BY posting_id"
                    + " HAVING sum(amount_cents) <> 0 OR count(*) <> 2) broken"))
        .as("postings that do not add up to zero")
        .isZero();
    assertThat(
            count(
                "SELECT count(*) FROM accounts a WHERE balance_cents <> (SELECT"
                    + " coalesce(sum(amount_cents), 0) FROM ledger_entries WHERE account_id ="
                    + " a.id)"))
        .as("balances that differ from the ledger")
        .isZero();
    assertThat(
            count(
                "SELECT count(*) FROM accounts a WHERE reserved_cents <> (SELECT"
                    + " coalesce(sum(amount_cents), 0) FROM holds WHERE source_account_id = a.id"
                    + " AND status = 'ACTIVE')"))
        .as("reserved amounts that differ from active holds")
        .isZero();
  }
}
