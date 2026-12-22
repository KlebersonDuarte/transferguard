package io.github.klebersonduarte.transferguard.accounts.account;

import io.github.klebersonduarte.transferguard.accounts.web.PageResponse;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class StatementRepository {

  private final JdbcClient jdbc;

  StatementRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  PageResponse<EntryResponse> find(UUID accountId, int page, int size) {
    List<EntryResponse> entries =
        jdbc.sql(
                """
                SELECT transfer_id, amount_cents, balance_after_cents, created_at
                FROM ledger_entries WHERE account_id = :accountId
                ORDER BY id DESC LIMIT :size OFFSET :offset
                """)
            .param("accountId", accountId)
            .param("size", size)
            .param("offset", (long) page * size)
            .query((rs, row) ->
                new EntryResponse(
                    rs.getObject("transfer_id", UUID.class),
                    rs.getLong("amount_cents"),
                    rs.getLong("balance_after_cents"),
                    rs.getObject("created_at", OffsetDateTime.class).toInstant()))
            .list();
    long total =
        jdbc.sql("SELECT count(*) FROM ledger_entries WHERE account_id = :accountId")
            .param("accountId", accountId)
            .query(Long.class)
            .single();
    return PageResponse.of(entries, page, size, total);
  }
}
