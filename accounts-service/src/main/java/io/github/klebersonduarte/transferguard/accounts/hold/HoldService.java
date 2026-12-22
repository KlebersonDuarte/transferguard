package io.github.klebersonduarte.transferguard.accounts.hold;

import io.github.klebersonduarte.transferguard.accounts.account.Account;
import io.github.klebersonduarte.transferguard.accounts.account.AccountRepository;
import io.github.klebersonduarte.transferguard.accounts.account.Ledger;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Reserves, settles and releases money. Repeating an operation returns the first result. */
@Service
public class HoldService {

  private final HoldRepository holds;
  private final AccountRepository accounts;
  private final Ledger ledger;

  public HoldService(HoldRepository holds, AccountRepository accounts, Ledger ledger) {
    this.holds = holds;
    this.accounts = accounts;
    this.ledger = ledger;
  }

  @Transactional
  public Hold reserve(ReserveFunds command) {
    UUID transferId = command.transferId();
    Optional<Hold> existing = lockAndFind(transferId);
    if (existing.isPresent()) {
      return existing.get();
    }

    Optional<Account> source =
        accounts
            .findByNumberAndOwner(command.sourceAccountNumber(), command.customerId())
            .map(account -> accounts.lock(List.of(account.id())).getFirst())
            .filter(Account::isActive);
    if (source.isEmpty()) {
      return reject(transferId, RejectionReason.SOURCE_ACCOUNT_UNAVAILABLE);
    }

    Optional<Account> destination =
        accounts
            .findCustomerAccount(command.destinationAccountNumber())
            .filter(Account::isActive)
            .filter(account -> !account.id().equals(source.get().id()));
    if (destination.isEmpty()) {
      return reject(transferId, RejectionReason.DESTINATION_ACCOUNT_UNAVAILABLE);
    }

    if (source.get().availableCents() < command.amountCents()) {
      return reject(transferId, RejectionReason.INSUFFICIENT_FUNDS);
    }

    accounts.changeReserved(source.get().id(), command.amountCents());
    return holds.insert(
        Hold.active(transferId, source.get().id(), destination.get().id(), command.amountCents()));
  }

  @Transactional
  public Hold settle(UUID transferId) {
    Hold hold =
        lockAndFind(transferId)
            .orElseThrow(() -> new HoldStateException("No reservation for " + transferId));
    return switch (hold.status()) {
      case SETTLED -> hold;
      case REJECTED, RELEASED ->
          throw new HoldStateException("Cannot settle a hold in state " + hold.status());
      case ACTIVE -> {
        accounts.lock(List.of(hold.sourceAccountId(), hold.destinationAccountId()));
        accounts.changeReserved(hold.sourceAccountId(), -hold.amountCents());
        ledger.post(
            transferId, hold.sourceAccountId(), hold.destinationAccountId(), hold.amountCents());
        yield holds.changeStatus(hold, HoldStatus.SETTLED);
      }
    };
  }

  /** Releasing an unknown transfer leaves a marker, so that a late reservation is refused. */
  @Transactional
  public Hold release(UUID transferId) {
    Optional<Hold> existing = lockAndFind(transferId);
    if (existing.isEmpty()) {
      return holds.insert(Hold.releasedBeforeReservation(transferId));
    }
    Hold hold = existing.get();
    return switch (hold.status()) {
      case RELEASED, REJECTED -> hold;
      case SETTLED -> throw new HoldStateException("Cannot release a settled hold");
      case ACTIVE -> {
        accounts.changeReserved(hold.sourceAccountId(), -hold.amountCents());
        yield holds.changeStatus(hold, HoldStatus.RELEASED);
      }
    };
  }

  private Hold reject(UUID transferId, RejectionReason reason) {
    return holds.insert(Hold.rejected(transferId, reason));
  }

  private Optional<Hold> lockAndFind(UUID transferId) {
    holds.lockTransfer(transferId);
    return holds.find(transferId);
  }
}
