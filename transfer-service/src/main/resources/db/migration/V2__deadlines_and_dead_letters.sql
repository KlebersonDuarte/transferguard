ALTER TABLE transfers
    DROP CONSTRAINT transfers_status_check,
    ADD COLUMN pending_outcome VARCHAR(30),
    ADD COLUMN due_at          TIMESTAMPTZ,
    ADD COLUMN attempts        INT NOT NULL DEFAULT 0;

UPDATE transfers SET pending_outcome = 'DECLINED' WHERE status = 'RELEASING';
UPDATE transfers SET due_at = now() WHERE status NOT IN ('COMPLETED', 'DECLINED');

ALTER TABLE transfers
    ADD CONSTRAINT transfers_status_check CHECK (status IN (
        'PENDING_RESERVATION', 'PENDING_RISK', 'SETTLING', 'RELEASING',
        'COMPLETED', 'DECLINED', 'EXPIRED')),
    ADD CONSTRAINT transfers_pending_outcome_check CHECK (
        (status = 'RELEASING') = (pending_outcome IS NOT NULL)
        AND pending_outcome IN ('DECLINED', 'EXPIRED')),
    ADD CONSTRAINT transfers_due_at_check CHECK (
        (status IN ('COMPLETED', 'DECLINED', 'EXPIRED')) = (due_at IS NULL));

CREATE INDEX transfers_due ON transfers (due_at) WHERE due_at IS NOT NULL;

CREATE TABLE dead_letters (
    id                 UUID PRIMARY KEY,
    original_topic     TEXT        NOT NULL,
    original_partition INT         NOT NULL,
    original_offset    BIGINT      NOT NULL,
    message_key        TEXT,
    payload            BYTEA,
    error_type         TEXT        NOT NULL,
    received_at        TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (original_topic, original_partition, original_offset)
);

GRANT UPDATE (pending_outcome, due_at, attempts) ON transfers TO transfers_app;
GRANT SELECT, INSERT ON dead_letters TO transfers_app;
