ALTER TABLE dead_letters
    ADD COLUMN status      VARCHAR(20) NOT NULL DEFAULT 'OPEN',
    ADD COLUMN replayed_at TIMESTAMPTZ,
    ADD COLUMN replayed_by VARCHAR(100),
    ADD CONSTRAINT dead_letters_status_check CHECK (status IN ('OPEN', 'REPLAYED')),
    ADD CONSTRAINT dead_letters_replay_check CHECK (
        (status = 'REPLAYED') = (replayed_at IS NOT NULL)
        AND (status = 'REPLAYED') = (replayed_by IS NOT NULL));

CREATE INDEX dead_letters_newest ON dead_letters (status, received_at DESC);
CREATE INDEX transfers_attention ON transfers (requested_at)
    WHERE status IN ('SETTLING', 'RELEASING') AND attempts >= 3;

GRANT UPDATE (status, replayed_at, replayed_by) ON dead_letters TO transfers_app;
