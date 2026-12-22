package io.github.klebersonduarte.transferguard.accounts.account;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class AccountRepository {

  private static final String SELECT =
      "SELECT id, number, status, balance_cents, reserved_cents FROM accounts ";

  private final JdbcClient jdbc;

  public AccountRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  public List<Account> findByOwner(String ownerId) {
    return jdbc.sql(SELECT + "WHERE owner_id = :ownerId ORDER BY number")
        .param("ownerId", ownerId)
        .query(Account.class)
        .list();
  }

  public Optional<Account> findByNumberAndOwner(String number, String ownerId) {
    return jdbc.sql(SELECT + "WHERE number = :number AND owner_id = :ownerId")
        .param("number", number)
        .param("ownerId", ownerId)
        .query(Account.class)
        .optional();
  }

  public Optional<Account> findCustomerAccount(String number) {
    return jdbc.sql(SELECT + "WHERE number = :number AND kind = 'CUSTOMER'")
        .param("number", number)
        .query(Account.class)
        .optional();
  }

  /** Always locks in the same order, so opposite transfers cannot block each other. */
  public List<Account> lock(Collection<UUID> ids) {
    return jdbc.sql(SELECT + "WHERE id IN (:ids) ORDER BY id FOR UPDATE")
        .param("ids", ids)
        .query(Account.class)
        .list();
  }

  boolean insertCustomerAccount(UUID id, String number, String ownerId) {
    return jdbc.sql(
                """
                INSERT INTO accounts (id, number, owner_id, kind)
                VALUES (:id, :number, :ownerId, 'CUSTOMER')
                ON CONFLICT (number) DO NOTHING
                """)
            .param("id", id)
            .param("number", number)
            .param("ownerId", ownerId)
            .update()
        == 1;
  }

  public void changeReserved(UUID id, long deltaCents) {
    jdbc.sql("UPDATE accounts SET reserved_cents = reserved_cents + :delta WHERE id = :id")
        .param("delta", deltaCents)
        .param("id", id)
        .update();
  }

  public long changeBalance(UUID id, long deltaCents) {
    return jdbc.sql(
            """
            UPDATE accounts SET balance_cents = balance_cents + :delta
            WHERE id = :id RETURNING balance_cents
            """)
        .param("delta", deltaCents)
        .param("id", id)
        .query(Long.class)
        .single();
  }
}
