package io.github.klebersonduarte.transferguard.accounts.hold;

import static io.github.klebersonduarte.transferguard.accounts.hold.RejectionReason.DESTINATION_ACCOUNT_UNAVAILABLE;
import static io.github.klebersonduarte.transferguard.accounts.hold.RejectionReason.INSUFFICIENT_FUNDS;
import static io.github.klebersonduarte.transferguard.accounts.hold.RejectionReason.SOURCE_ACCOUNT_UNAVAILABLE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.klebersonduarte.transferguard.accounts.IntegrationTest;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;

class HoldServiceTest extends IntegrationTest {

  @Autowired HoldService holds;

  private final UUID transferId = UUID.randomUUID();
  private String source;
  private String destination;

  @BeforeEach
  void openAccounts() {
    source = openAccount("ana", 10_000);
    destination = openAccount("bruno", 500);
  }

  private Hold reserve(long amountCents) {
    return holds.reserve(
        new ReservationRequest(transferId, "ana", source, destination, amountCents));
  }

  private void assertRejected(Hold hold, RejectionReason reason) {
    assertThat(hold.status()).isEqualTo(HoldStatus.REJECTED);
    assertThat(hold.reason()).isEqualTo(reason);
    assertThat(reserved(source)).isZero();
    assertThat(balance(source)).isEqualTo(10_000);
  }

  @Test
  void reservingKeepsTheBalanceAndSetsMoneyAside() {
    Hold hold = reserve(4_000);

    assertThat(hold.status()).isEqualTo(HoldStatus.ACTIVE);
    assertThat(balance(source)).isEqualTo(10_000);
    assertThat(reserved(source)).isEqualTo(4_000);
    assertThat(balance(destination)).isEqualTo(500);
  }

  @Test
  void theWholeBalanceCanBeReserved() {
    assertThat(reserve(10_000).status()).isEqualTo(HoldStatus.ACTIVE);
  }

  @Test
  void repeatingAReservationReservesOnce() {
    Hold first = reserve(4_000);

    assertThat(reserve(4_000)).isEqualTo(first);
    assertThat(reserved(source)).isEqualTo(4_000);
  }

  @Test
  void moneyAlreadyReservedCannotBeReservedAgain() {
    holds.reserve(new ReservationRequest(UUID.randomUUID(), "ana", source, destination, 10_000));

    Hold hold = reserve(1);

    assertThat(hold.reason()).isEqualTo(INSUFFICIENT_FUNDS);
    assertThat(reserved(source)).isEqualTo(10_000);
  }

  @Test
  void rejectsMoreThanTheAvailableAmount() {
    assertRejected(reserve(10_001), INSUFFICIENT_FUNDS);
  }

  @Test
  void aRejectionIsFinalEvenIfRepeated() {
    reserve(10_001);

    assertRejected(reserve(1), INSUFFICIENT_FUNDS);
  }

  @Test
  void someoneElsesAccountLooksUnknown() {
    Hold foreign =
        holds.reserve(new ReservationRequest(transferId, "bruno", source, destination, 1_000));
    Hold unknown =
        holds.reserve(new ReservationRequest(UUID.randomUUID(), "bruno", "1", destination, 1_000));

    assertRejected(foreign, SOURCE_ACCOUNT_UNAVAILABLE);
    assertThat(unknown.reason()).isEqualTo(foreign.reason());
  }

  @Test
  void rejectsABlockedSource() {
    block(source);
    assertRejected(reserve(1_000), SOURCE_ACCOUNT_UNAVAILABLE);
  }

  @Test
  void rejectsABlockedDestination() {
    block(destination);
    assertRejected(reserve(1_000), DESTINATION_ACCOUNT_UNAVAILABLE);
  }

  @Test
  void rejectsUnknownInternalOrSameDestination() {
    for (String number : new String[] {"1", "000000", source}) {
      Hold hold =
          holds.reserve(new ReservationRequest(UUID.randomUUID(), "ana", source, number, 1_000));
      assertRejected(hold, DESTINATION_ACCOUNT_UNAVAILABLE);
    }
  }

  @ParameterizedTest
  @ValueSource(longs = {0, -1, Long.MIN_VALUE})
  void refusesAmountsThatAreNotPositive(long amountCents) {
    assertThatThrownBy(() -> reserve(amountCents)).isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void settlingMovesTheReservedMoneyOnce() {
    reserve(4_000);

    holds.settle(transferId);
    Hold repeated = holds.settle(transferId);

    assertThat(repeated.status()).isEqualTo(HoldStatus.SETTLED);
    assertThat(balance(source)).isEqualTo(6_000);
    assertThat(reserved(source)).isZero();
    assertThat(balance(destination)).isEqualTo(4_500);
  }

  @Test
  void settlementRecordsDebitAndCreditWithResultingBalances() {
    reserve(4_000);
    holds.settle(transferId);

    var entries =
        jdbc.sql(
                "SELECT amount_cents || ':' || balance_after_cents FROM ledger_entries WHERE"
                    + " transfer_id = ? ORDER BY amount_cents")
            .param(transferId)
            .query(String.class)
            .list();

    assertThat(entries).containsExactly("-4000:6000", "4000:4500");
  }

  @Test
  void blockingTheDestinationAfterTheReservationDoesNotStopSettlement() {
    reserve(4_000);
    block(destination);

    assertThat(holds.settle(transferId).status()).isEqualTo(HoldStatus.SETTLED);
  }

  @Test
  void releasingReturnsTheMoneyOnce() {
    reserve(4_000);

    holds.release(transferId);
    Hold repeated = holds.release(transferId);

    assertThat(repeated.status()).isEqualTo(HoldStatus.RELEASED);
    assertThat(reserved(source)).isZero();
    assertThat(balance(source)).isEqualTo(10_000);
  }

  @Test
  void releasingBeforeTheReservationPreventsALateReservation() {
    assertThat(holds.release(transferId).status()).isEqualTo(HoldStatus.RELEASED);

    assertThat(reserve(4_000).status()).isEqualTo(HoldStatus.RELEASED);
    assertThat(reserved(source)).isZero();
  }

  @Test
  void releasingARejectedReservationChangesNothing() {
    reserve(10_001);

    assertThat(holds.release(transferId).status()).isEqualTo(HoldStatus.REJECTED);
  }

  @Test
  void settledMoneyCannotBeReleased() {
    reserve(4_000);
    holds.settle(transferId);

    assertThatThrownBy(() -> holds.release(transferId)).isInstanceOf(HoldStateException.class);
    assertThat(balance(destination)).isEqualTo(4_500);
  }

  @Test
  void onlyActiveReservationsCanBeSettled() {
    assertThatThrownBy(() -> holds.settle(transferId)).isInstanceOf(HoldStateException.class);

    reserve(4_000);
    holds.release(transferId);

    assertThatThrownBy(() -> holds.settle(transferId)).isInstanceOf(HoldStateException.class);
    assertThat(balance(destination)).isEqualTo(500);
  }
}
