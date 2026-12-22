package io.github.klebersonduarte.transferguard.transfers;

import java.time.Instant;
import java.util.UUID;

record DeadLetter(
    UUID id,
    String topic,
    String key,
    String errorType,
    Instant receivedAt,
    DeadLetterStatus status,
    boolean replayable,
    Instant replayedAt,
    String replayedBy) {}
