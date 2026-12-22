package io.github.klebersonduarte.transferguard.accounts.account;

import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Opens fictitious customer accounts. There is no public operation for this. */
@Service
public class AccountOpening {

  private static final UUID FUNDING_ACCOUNT_ID = new UUID(0, 0);

  private final AccountRepository accounts;
  private final Ledger ledger;

  public AccountOpening(AccountRepository accounts, Ledger ledger) {
    this.accounts = accounts;
    this.ledger = ledger;
  }

  /** Returns false when the number is already in use. */
  @Transactional
  public boolean open(String number, String ownerId, long openingBalanceCents) {
    if (openingBalanceCents < 0) {
      throw new IllegalArgumentException("The opening balance cannot be negative");
    }
    UUID id = UUID.randomUUID();
    if (!accounts.insertCustomerAccount(id, number, ownerId)) {
      return false;
    }
    if (openingBalanceCents > 0) {
      accounts.lock(List.of(FUNDING_ACCOUNT_ID, id));
      ledger.post(null, FUNDING_ACCOUNT_ID, id, openingBalanceCents);
    }
    return true;
  }
}
