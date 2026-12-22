package io.github.klebersonduarte.transferguard.transfers;

import io.github.klebersonduarte.transferguard.common.web.PageResponse;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class TransferRepository {

  private static final String SELECT =
      """
      SELECT id, customer_id, source_account_number, destination_account_number, amount_cents,
          status, reason_codes, requested_at, updated_at
      FROM transfers
      """;

  private static final String CUSTOMER_FILTER =
      " WHERE customer_id = :customerId AND (:status::varchar IS NULL OR status = :status)";

  private final JdbcClient jdbc;

  TransferRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  Optional<Transfer> insert(TransferOrder order) {
    return jdbc.sql(
            """
            INSERT INTO transfers (id, customer_id, idempotency_key, source_account_number,
                destination_account_number, amount_cents, status)
            VALUES (:id, :customerId, :key, :source, :destination, :amount, :status)
            ON CONFLICT (customer_id, idempotency_key) DO NOTHING
            RETURNING id, customer_id, source_account_number, destination_account_number,
                amount_cents, status, reason_codes, requested_at, updated_at
            """)
        .param("id", UUID.randomUUID())
        .param("customerId", order.customerId())
        .param("key", order.idempotencyKey())
        .param("source", order.sourceAccountNumber())
        .param("destination", order.destinationAccountNumber())
        .param("amount", order.amountCents())
        .param("status", TransferStatus.PENDING_RESERVATION.name())
        .query(TransferRepository::toTransfer)
        .optional();
  }

  Transfer getByKey(String customerId, String idempotencyKey) {
    return jdbc.sql(SELECT + " WHERE customer_id = :customerId AND idempotency_key = :key")
        .param("customerId", customerId)
        .param("key", idempotencyKey)
        .query(TransferRepository::toTransfer)
        .single();
  }

  Optional<Transfer> findByIdAndCustomer(UUID id, String customerId) {
    return jdbc.sql(SELECT + " WHERE id = :id AND customer_id = :customerId")
        .param("id", id)
        .param("customerId", customerId)
        .query(TransferRepository::toTransfer)
        .optional();
  }

  Optional<Transfer> lock(UUID id) {
    return jdbc.sql(SELECT + " WHERE id = :id FOR UPDATE")
        .param("id", id)
        .query(TransferRepository::toTransfer)
        .optional();
  }

  PageResponse<Transfer> findByCustomer(
      String customerId, TransferStatus status, int page, int size) {
    String statusName = status == null ? null : status.name();
    List<Transfer> transfers =
        jdbc.sql(
                SELECT
                    + CUSTOMER_FILTER
                    + " ORDER BY requested_at DESC, id LIMIT :size OFFSET :offset")
            .param("customerId", customerId)
            .param("status", statusName)
            .param("size", size)
            .param("offset", (long) page * size)
            .query(TransferRepository::toTransfer)
            .list();
    long total =
        jdbc.sql("SELECT count(*) FROM transfers" + CUSTOMER_FILTER)
            .param("customerId", customerId)
            .param("status", statusName)
            .query(Long.class)
            .single();
    return PageResponse.of(transfers, page, size, total);
  }

  void changeStatus(UUID id, TransferStatus status, List<String> reasonCodes) {
    jdbc.sql(
            """
            UPDATE transfers SET status = :status, reason_codes = :reasons, updated_at = now()
            WHERE id = :id
            """)
        .param("status", status.name())
        .param("reasons", reasonCodes.toArray(String[]::new))
        .param("id", id)
        .update();
  }

  void recordStep(UUID id, TransferStatus from, TransferStatus to, List<String> reasonCodes) {
    jdbc.sql(
            """
            INSERT INTO transfer_history (transfer_id, from_status, to_status, reason_codes)
            VALUES (:id, :from, :to, :reasons)
            """)
        .param("id", id)
        .param("from", from == null ? null : from.name())
        .param("to", to.name())
        .param("reasons", reasonCodes.toArray(String[]::new))
        .update();
  }

  List<TransferStep> history(UUID id) {
    return jdbc.sql(
            """
            SELECT from_status, to_status, reason_codes, occurred_at
            FROM transfer_history WHERE transfer_id = :id ORDER BY id
            """)
        .param("id", id)
        .query((rs, row) ->
            new TransferStep(
                toStatus(rs.getString("from_status")),
                toStatus(rs.getString("to_status")),
                toList(rs, "reason_codes"),
                toInstant(rs, "occurred_at")))
        .list();
  }

  private static Transfer toTransfer(ResultSet rs, int row) throws SQLException {
    return new Transfer(
        rs.getObject("id", UUID.class),
        rs.getString("customer_id"),
        rs.getString("source_account_number"),
        rs.getString("destination_account_number"),
        rs.getLong("amount_cents"),
        toStatus(rs.getString("status")),
        toList(rs, "reason_codes"),
        toInstant(rs, "requested_at"),
        toInstant(rs, "updated_at"));
  }

  private static TransferStatus toStatus(String name) {
    return name == null ? null : TransferStatus.valueOf(name);
  }

  private static List<String> toList(ResultSet rs, String column) throws SQLException {
    return List.of((String[]) rs.getArray(column).getArray());
  }

  private static Instant toInstant(ResultSet rs, String column) throws SQLException {
    return rs.getObject(column, OffsetDateTime.class).toInstant();
  }
}
