GRANT SELECT (id, status, source_account_number, destination_account_number, amount_cents, requested_at)
    ON transfers TO auditor;
