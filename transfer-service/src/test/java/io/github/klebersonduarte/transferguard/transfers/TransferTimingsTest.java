package io.github.klebersonduarte.transferguard.transfers;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class TransferTimingsTest {

  @ParameterizedTest
  @CsvSource({"0, 5", "1, 10", "3, 40", "4, 60", "1000, 60"})
  void intervalsGrowUntilTheMaximum(int attempts, long expectedSeconds) {
    var timings =
        new TransferTimings(Duration.ofSeconds(30), Duration.ofSeconds(5), Duration.ofMinutes(1));

    assertThat(timings.retryAfter(attempts)).hasSeconds(expectedSeconds);
  }
}
