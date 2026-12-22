GRANT SELECT (id, number, balance_cents, reserved_cents) ON accounts TO auditor;
GRANT SELECT (transfer_id, source_account_id, amount_cents, status) ON holds TO auditor;
GRANT SELECT (id, posting_id, transfer_id, account_id, amount_cents) ON ledger_entries TO auditor;
