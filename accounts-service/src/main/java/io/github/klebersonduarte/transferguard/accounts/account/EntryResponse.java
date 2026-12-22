package io.github.klebersonduarte.transferguard.accounts.account;

import java.time.Instant;
import java.util.UUID;

record EntryResponse(
    UUID transferId, long amountCents, long balanceAfterCents, Instant createdAt) {}
