CREATE TABLE accounts (
    id             UUID PRIMARY KEY,
    number         VARCHAR(20) NOT NULL UNIQUE,
    owner_id       VARCHAR(100),
    kind           VARCHAR(10) NOT NULL CHECK (kind IN ('CUSTOMER', 'INTERNAL')),
    status         VARCHAR(10) NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'BLOCKED')),
    balance_cents  BIGINT NOT NULL DEFAULT 0,
    reserved_cents BIGINT NOT NULL DEFAULT 0 CHECK (reserved_cents >= 0),
    created_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT customer_has_owner CHECK ((kind = 'CUSTOMER') = (owner_id IS NOT NULL)),
    CONSTRAINT customer_never_overdrawn CHECK (kind = 'INTERNAL' OR balance_cents >= reserved_cents)
);

CREATE INDEX accounts_owner_id_idx ON accounts (owner_id);

CREATE TABLE holds (
    transfer_id            UUID PRIMARY KEY,
    source_account_id      UUID REFERENCES accounts (id),
    destination_account_id UUID REFERENCES accounts (id),
    amount_cents           BIGINT CHECK (amount_cents > 0),
    status                 VARCHAR(10) NOT NULL
        CHECK (status IN ('ACTIVE', 'REJECTED', 'SETTLED', 'RELEASED')),
    reason                 VARCHAR(60),
    created_at             TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at             TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT hold_with_money_is_complete CHECK (
        status NOT IN ('ACTIVE', 'SETTLED')
        OR (source_account_id IS NOT NULL AND destination_account_id IS NOT NULL AND amount_cents IS NOT NULL)
    )
);

CREATE INDEX holds_active_source_idx ON holds (source_account_id) WHERE status = 'ACTIVE';

CREATE TABLE ledger_entries (
    id                  BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    posting_id          UUID NOT NULL,
    transfer_id         UUID REFERENCES holds (transfer_id),
    account_id          UUID NOT NULL REFERENCES accounts (id),
    amount_cents        BIGINT NOT NULL CHECK (amount_cents <> 0),
    balance_after_cents BIGINT NOT NULL,
    created_at          TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (posting_id, account_id)
);

CREATE UNIQUE INDEX ledger_entries_transfer_account_idx
    ON ledger_entries (transfer_id, account_id) WHERE transfer_id IS NOT NULL;
CREATE INDEX ledger_entries_statement_idx ON ledger_entries (account_id, id DESC);

-- Source of the fictitious opening balances, so that every posting adds up to zero.
INSERT INTO accounts (id, number, kind)
VALUES ('00000000-0000-0000-0000-000000000000', '000000', 'INTERNAL');

GRANT SELECT, INSERT ON accounts, holds, ledger_entries TO accounts_app;
GRANT UPDATE (balance_cents, reserved_cents) ON accounts TO accounts_app;
GRANT UPDATE (status, updated_at) ON holds TO accounts_app;
