CREATE TABLE transfers (
    id                         UUID PRIMARY KEY,
    customer_id                VARCHAR(100) NOT NULL,
    idempotency_key            VARCHAR(100) NOT NULL,
    source_account_number      VARCHAR(20)  NOT NULL,
    destination_account_number VARCHAR(20)  NOT NULL,
    amount_cents               BIGINT       NOT NULL CHECK (amount_cents > 0),
    status                     VARCHAR(30)  NOT NULL CHECK (status IN (
        'PENDING_RESERVATION', 'PENDING_RISK', 'SETTLING', 'RELEASING', 'COMPLETED', 'DECLINED')),
    reason_codes               TEXT[]       NOT NULL DEFAULT '{}',
    requested_at               TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at                 TIMESTAMPTZ  NOT NULL DEFAULT now(),
    UNIQUE (customer_id, idempotency_key),
    CHECK (source_account_number <> destination_account_number)
);

CREATE INDEX transfers_by_customer ON transfers (customer_id, requested_at DESC, id);

CREATE TABLE transfer_history (
    id           BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    transfer_id  UUID        NOT NULL REFERENCES transfers (id),
    from_status  VARCHAR(30),
    to_status    VARCHAR(30) NOT NULL,
    reason_codes TEXT[]      NOT NULL DEFAULT '{}',
    occurred_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX transfer_history_by_transfer ON transfer_history (transfer_id, id);

CREATE TABLE outbox (
    id           BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    message_id   UUID        NOT NULL UNIQUE,
    topic        VARCHAR(100) NOT NULL,
    message_key  VARCHAR(100) NOT NULL,
    payload      BYTEA       NOT NULL,
    created_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    published_at TIMESTAMPTZ
);

CREATE INDEX outbox_unpublished ON outbox (message_key, id) WHERE published_at IS NULL;

CREATE TABLE processed_messages (
    message_id   UUID PRIMARY KEY,
    processed_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

GRANT SELECT, INSERT, UPDATE (status, reason_codes, updated_at) ON transfers TO transfers_app;
GRANT SELECT, INSERT ON transfer_history TO transfers_app;
GRANT SELECT, INSERT, UPDATE (published_at) ON outbox TO transfers_app;
GRANT SELECT, INSERT ON processed_messages TO transfers_app;
