package io.github.klebersonduarte.transferguard.accounts.hold;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.klebersonduarte.transferguard.accounts.IntegrationTest;
import io.github.klebersonduarte.transferguard.testsupport.Concurrently;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.beans.factory.annotation.Autowired;

@Timeout(60)
class HoldConcurrencyTest extends IntegrationTest {

  @Autowired HoldService holds;

  @Test
  void oneHundredReservationsWithFundsForTenAcceptExactlyTen() throws Exception {
    String source = openAccount("ana", 10_000);
    String destination = openAccount("bruno", 0);

    List<Hold> results =
        Concurrently.run(
            100,
            i ->
                () ->
                    holds.reserve(
                        new ReservationRequest(
                            UUID.randomUUID(), "ana", source, destination, 1_000)));

    assertThat(results).filteredOn(hold -> hold.status() == HoldStatus.ACTIVE).hasSize(10);
    assertThat(results)
        .filteredOn(hold -> hold.reason() == RejectionReason.INSUFFICIENT_FUNDS)
        .hasSize(90);
    assertThat(reserved(source)).isEqualTo(10_000);
  }

  @Test
  void simultaneousRepetitionsReserveOnce() throws Exception {
    String source = openAccount("ana", 10_000);
    String destination = openAccount("bruno", 0);
    var command = new ReservationRequest(UUID.randomUUID(), "ana", source, destination, 1_000);

    List<Hold> results = Concurrently.run(20, i -> () -> holds.reserve(command));

    assertThat(results).allMatch(hold -> hold.status() == HoldStatus.ACTIVE);
    assertThat(reserved(source)).isEqualTo(1_000);
  }

  private static ReservationRequest alternating(int i, String ana, String bruno) {
    return i % 2 == 0
        ? new ReservationRequest(UUID.randomUUID(), "ana", ana, bruno, 1_000)
        : new ReservationRequest(UUID.randomUUID(), "bruno", bruno, ana, 700);
  }

  @Test
  void oppositeReservationsDoNotDeadlock() throws Exception {
    String ana = openAccount("ana", 100_000);
    String bruno = openAccount("bruno", 100_000);

    Concurrently.run(60, i -> () -> holds.reserve(alternating(i, ana, bruno)));

    assertThat(reserved(ana)).isEqualTo(30 * 1_000);
    assertThat(reserved(bruno)).isEqualTo(30 * 700);
  }

  @Test
  void oppositeTransfersSettleWithoutDeadlock() throws Exception {
    String ana = openAccount("ana", 100_000);
    String bruno = openAccount("bruno", 100_000);
    List<UUID> transfers = new ArrayList<>();
    for (int i = 0; i < 60; i++) {
      transfers.add(holds.reserve(alternating(i, ana, bruno)).transferId());
    }

    Concurrently.run(
        120,
        i ->
            () ->
                i < 60
                    ? holds.settle(transfers.get(i))
                    : holds.reserve(alternating(i, ana, bruno)));

    assertThat(balance(ana)).isEqualTo(100_000 - 30 * 1_000 + 30 * 700);
    assertThat(balance(bruno)).isEqualTo(100_000 + 30 * 1_000 - 30 * 700);
    assertThat(reserved(ana)).isEqualTo(30 * 1_000);
    assertThat(reserved(bruno)).isEqualTo(30 * 700);
  }

  @Test
  void simultaneousSettleAndReleaseHaveOneWinner() throws Exception {
    String source = openAccount("ana", 10_000);
    String destination = openAccount("bruno", 0);
    UUID transferId = UUID.randomUUID();
    holds.reserve(new ReservationRequest(transferId, "ana", source, destination, 1_000));

    List<Boolean> succeeded =
        Concurrently.run(
            2,
            i ->
                () -> {
                  try {
                    if (i == 0) {
                      holds.settle(transferId);
                    } else {
                      holds.release(transferId);
                    }
                    return true;
                  } catch (HoldStateException e) {
                    return false;
                  }
                });

    assertThat(succeeded).containsOnlyOnce(true);
    assertThat(balance(source) + balance(destination)).isEqualTo(10_000);
    assertThat(reserved(source)).isZero();
  }
}
