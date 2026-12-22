package io.github.klebersonduarte.transferguard.transfers;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("transferguard.timings")
record TransferTimings(Duration answerDeadline, Duration firstRetry, Duration maxRetry) {

  private static final int MAX_DOUBLINGS = 16;

  Duration retryAfter(int attempts) {
    Duration delay = firstRetry.multipliedBy(1L << Math.min(attempts, MAX_DOUBLINGS));
    return delay.compareTo(maxRetry) < 0 ? delay : maxRetry;
  }
}
