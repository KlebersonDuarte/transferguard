package io.github.klebersonduarte.transferguard.accounts.account;

import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** The only place that changes a balance. Every debit has a credit of the same value. */
@Component
public class Ledger {

  private final JdbcClient jdbc;
  private final AccountRepository accounts;

  public Ledger(JdbcClient jdbc, AccountRepository accounts) {
    this.jdbc = jdbc;
    this.accounts = accounts;
  }

  /** The caller must already hold the lock on both accounts. */
  @Transactional(propagation = Propagation.MANDATORY)
  public void post(UUID transferId, UUID debitedId, UUID creditedId, long amountCents) {
    UUID postingId = UUID.randomUUID();
    record(postingId, transferId, debitedId, -amountCents);
    record(postingId, transferId, creditedId, amountCents);
  }

  private void record(UUID postingId, UUID transferId, UUID accountId, long amountCents) {
    long balanceAfter = accounts.changeBalance(accountId, amountCents);
    jdbc.sql(
            """
            INSERT INTO ledger_entries
                (posting_id, transfer_id, account_id, amount_cents, balance_after_cents)
            VALUES (:postingId, :transferId, :accountId, :amount, :balanceAfter)
            """)
        .param("postingId", postingId)
        .param("transferId", transferId)
        .param("accountId", accountId)
        .param("amount", amountCents)
        .param("balanceAfter", balanceAfter)
        .update();
  }
}
