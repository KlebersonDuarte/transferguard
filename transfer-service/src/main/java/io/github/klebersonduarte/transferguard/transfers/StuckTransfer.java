package io.github.klebersonduarte.transferguard.transfers;

import java.time.Instant;
import java.util.UUID;

record StuckTransfer(
    UUID id, TransferStatus status, int attempts, Instant requestedAt, Instant updatedAt) {}
