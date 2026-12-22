package io.github.klebersonduarte.transferguard.accounts.hold;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.klebersonduarte.transferguard.accounts.IntegrationTest;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.IntFunction;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.beans.factory.annotation.Autowired;

@Timeout(60)
class HoldConcurrencyTest extends IntegrationTest {

  @Autowired HoldService holds;

  private static <T> List<T> runTogether(int tasks, IntFunction<Callable<T>> task)
      throws Exception {
    var start = new CountDownLatch(1);
    try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
      List<Future<T>> futures = new ArrayList<>();
      for (int i = 0; i < tasks; i++) {
        Callable<T> callable = task.apply(i);
        futures.add(
            executor.submit(() -> {
              start.await();
              return callable.call();
            }));
      }
      start.countDown();
      List<T> results = new ArrayList<>();
      for (Future<T> future : futures) {
        results.add(future.get(50, TimeUnit.SECONDS));
      }
      return results;
    }
  }

  @Test
  void oneHundredReservationsWithFundsForTenAcceptExactlyTen() throws Exception {
    String source = openAccount("ana", 10_000);
    String destination = openAccount("bruno", 0);

    List<Hold> results =
        runTogether(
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

    List<Hold> results = runTogether(20, i -> () -> holds.reserve(command));

    assertThat(results).allMatch(hold -> hold.status() == HoldStatus.ACTIVE);
    assertThat(reserved(source)).isEqualTo(1_000);
  }

  @Test
  void oppositeTransfersSettleWithoutDeadlock() throws Exception {
    String ana = openAccount("ana", 100_000);
    String bruno = openAccount("bruno", 100_000);
    List<UUID> transfers = new ArrayList<>();
    for (int i = 0; i < 60; i++) {
      boolean fromAna = i % 2 == 0;
      Hold hold =
          holds.reserve(
              new ReservationRequest(
                  UUID.randomUUID(),
                  fromAna ? "ana" : "bruno",
                  fromAna ? ana : bruno,
                  fromAna ? bruno : ana,
                  fromAna ? 1_000 : 700));
      transfers.add(hold.transferId());
    }

    runTogether(60, i -> () -> holds.settle(transfers.get(i)));

    assertThat(balance(ana)).isEqualTo(100_000 - 30 * 1_000 + 30 * 700);
    assertThat(balance(bruno)).isEqualTo(100_000 + 30 * 1_000 - 30 * 700);
  }

  @Test
  void simultaneousSettleAndReleaseHaveOneWinner() throws Exception {
    String source = openAccount("ana", 10_000);
    String destination = openAccount("bruno", 0);
    UUID transferId = UUID.randomUUID();
    holds.reserve(new ReservationRequest(transferId, "ana", source, destination, 1_000));

    List<Boolean> succeeded =
        runTogether(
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
