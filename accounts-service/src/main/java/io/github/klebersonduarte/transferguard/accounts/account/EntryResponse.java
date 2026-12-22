package io.github.klebersonduarte.transferguard.accounts.account;

import java.time.Instant;
import java.util.UUID;

/** Negative amounts are debits. An opening deposit has no transfer. */
record EntryResponse(
    UUID transferId, long amountCents, long balanceAfterCents, Instant createdAt) {}
