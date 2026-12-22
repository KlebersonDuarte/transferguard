-- +goose Up
CREATE TABLE assessments (
    transfer_id           UUID PRIMARY KEY,
    source_account_number VARCHAR(20) NOT NULL,
    amount_cents          BIGINT      NOT NULL CHECK (amount_cents > 0),
    requested_at          TIMESTAMPTZ NOT NULL,
    decision              VARCHAR(10) NOT NULL CHECK (decision IN ('APPROVED', 'DECLINED')),
    reason_codes          TEXT[]      NOT NULL,
    assessed_at           TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX assessments_by_account ON assessments (source_account_number, requested_at);

GRANT SELECT, INSERT ON assessments TO risk_app;
