package io.github.klebersonduarte.transferguard.transfers;

import java.time.Instant;
import java.util.List;

record TransferStep(
    TransferStatus fromStatus,
    TransferStatus toStatus,
    List<String> reasonCodes,
    Instant occurredAt) {}
