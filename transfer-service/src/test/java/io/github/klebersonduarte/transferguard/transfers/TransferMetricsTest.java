package io.github.klebersonduarte.transferguard.transfers;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import io.github.klebersonduarte.transferguard.contracts.v1.ReservationRejected;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.time.Duration;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class TransferMetricsTest extends FlowTest {

  @Autowired MeterRegistry registry;

  private long declined() {
    Timer timer =
        registry.find("transferguard.transfers.finished").tag("outcome", "DECLINED").timer();
    return timer == null ? 0 : timer.count();
  }

  private double gauge(String name) {
    return registry.get(name).gauge().value();
  }

  @Test
  void countsEachFinishedTransferOnce() {
    long before = declined();
    var rejection =
        accounts()
            .setReservationRejected(
                ReservationRejected.newBuilder().setReasonCode("INSUFFICIENT_FUNDS"))
            .build();

    send(rejection);
    send(rejection);
    send(settled());
    expectStatus(TransferStatus.DECLINED);

    await().atMost(Duration.ofSeconds(5)).until(() -> declined() == before + 1);
  }

  @Test
  void reportsWhatNeedsAttention() {
    double stuckBefore = gauge("transferguard.transfers.stuck");
    double lettersBefore = gauge("transferguard.dead.letters.open");

    jdbc.sql("UPDATE transfers SET status = 'SETTLING', attempts = 3 WHERE id = ?")
        .param(id)
        .update();
    jdbc.sql(
            """
            INSERT INTO dead_letters (id, original_topic, original_partition, original_offset,
                error_type)
            VALUES (?, 'risk.events', 0, ?, 'InvalidMessageException')
            """)
        .params(UUID.randomUUID(), System.nanoTime())
        .update();

    assertThat(gauge("transferguard.transfers.stuck")).isEqualTo(stuckBefore + 1);
    assertThat(gauge("transferguard.dead.letters.open")).isEqualTo(lettersBefore + 1);
    await().atMost(Duration.ofSeconds(20)).until(() -> gauge("transferguard.outbox.waiting") == 0);
  }
}
