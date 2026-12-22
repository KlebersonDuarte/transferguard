package io.github.klebersonduarte.transferguard.transfers;

import java.time.Instant;

record TransferFinished(TransferStatus outcome, Instant requestedAt) {}
