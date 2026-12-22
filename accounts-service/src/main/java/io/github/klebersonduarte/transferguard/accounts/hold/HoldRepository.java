package io.github.klebersonduarte.transferguard.accounts.hold;

import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class HoldRepository {

  private final JdbcClient jdbc;

  HoldRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  /** Works even before the hold exists. The lock ends with the transaction. */
  void lockTransfer(UUID transferId) {
    jdbc.sql("SELECT pg_advisory_xact_lock(hashtextextended(:id, 0))")
        .param("id", transferId.toString())
        .query((rs, row) -> true)
        .single();
  }

  Optional<Hold> find(UUID transferId) {
    return jdbc.sql(
            """
            SELECT transfer_id, source_account_id, destination_account_id, amount_cents, status,
                reason
            FROM holds WHERE transfer_id = :id
            """)
        .param("id", transferId)
        .query(Hold.class)
        .optional();
  }

  Hold insert(Hold hold) {
    jdbc.sql(
            """
            INSERT INTO holds (transfer_id, source_account_id, destination_account_id,
                amount_cents, status, reason)
            VALUES (:transferId, :sourceId, :destinationId, :amount, :status, :reason)
            """)
        .param("transferId", hold.transferId())
        .param("sourceId", hold.sourceAccountId())
        .param("destinationId", hold.destinationAccountId())
        .param("amount", hold.amountCents())
        .param("status", hold.status().name())
        .param("reason", hold.reason() == null ? null : hold.reason().name())
        .update();
    return hold;
  }

  Hold changeStatus(Hold hold, HoldStatus status) {
    jdbc.sql("UPDATE holds SET status = :status, updated_at = now() WHERE transfer_id = :id")
        .param("status", status.name())
        .param("id", hold.transferId())
        .update();
    return hold.withStatus(status);
  }
}
