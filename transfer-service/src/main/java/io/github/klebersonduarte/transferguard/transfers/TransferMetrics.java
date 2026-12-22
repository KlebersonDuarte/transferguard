package io.github.klebersonduarte.transferguard.transfers;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.time.Duration;
import java.time.Instant;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
class TransferMetrics {

  private final MeterRegistry registry;

  TransferMetrics(
      MeterRegistry registry, TransferRepository transfers, DeadLetterRepository deadLetters) {
    this.registry = registry;
    Gauge.builder("transferguard.transfers.stuck", transfers, TransferRepository::countStuck)
        .description("Transfers whose settlement or release keeps being repeated")
        .register(registry);
    Gauge.builder(
            "transferguard.dead.letters.open",
            deadLetters,
            letters -> letters.count(DeadLetterStatus.OPEN))
        .description("Failed messages waiting for an operator")
        .register(registry);
  }

  @TransactionalEventListener
  void record(TransferFinished finished) {
    Timer.builder("transferguard.transfers.finished")
        .description("Time from the request to the final outcome")
        .tag("outcome", finished.outcome().name())
        .publishPercentileHistogram()
        .register(registry)
        .record(Duration.between(finished.requestedAt(), Instant.now()));
  }
}
