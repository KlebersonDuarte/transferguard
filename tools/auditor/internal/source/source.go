package source

import (
	"context"
	"fmt"

	"github.com/jackc/pgx/v5"

	"github.com/KlebersonDuarte/transferguard/tools/auditor/internal/audit"
)

func ReadLedger(ctx context.Context, accounts *pgx.Conn) (audit.Ledger, error) {
	var ledger audit.Ledger
	snapshot := pgx.TxOptions{IsoLevel: pgx.RepeatableRead, AccessMode: pgx.ReadOnly}
	err := pgx.BeginTxFunc(ctx, accounts, snapshot, func(tx pgx.Tx) error {
		err := tx.QueryRow(ctx, "SELECT coalesce(sum(amount_cents), 0)::bigint FROM ledger_entries").
			Scan(&ledger.TotalCents)
		if err != nil {
			return err
		}
		if ledger.Unbalanced, err = list[audit.Posting](ctx, tx, `
			SELECT posting_id::text, sum(amount_cents)::bigint
			FROM ledger_entries GROUP BY posting_id HAVING sum(amount_cents) <> 0
			ORDER BY 1`); err != nil {
			return err
		}
		if ledger.Accounts, err = list[audit.Account](ctx, tx, `
			SELECT a.number, a.balance_cents, a.reserved_cents,
				coalesce((SELECT sum(e.amount_cents) FROM ledger_entries e WHERE e.account_id = a.id), 0)::bigint,
				coalesce((SELECT sum(h.amount_cents) FROM holds h
					WHERE h.source_account_id = a.id AND h.status = 'ACTIVE'), 0)::bigint
			FROM accounts a ORDER BY a.number`); err != nil {
			return err
		}
		if ledger.Entries, err = list[audit.Entry](ctx, tx, `
			SELECT e.transfer_id::text, a.number, e.amount_cents
			FROM ledger_entries e JOIN accounts a ON a.id = e.account_id
			WHERE e.transfer_id IS NOT NULL ORDER BY e.id`); err != nil {
			return err
		}
		ledger.Holds, err = list[audit.Hold](ctx, tx, "SELECT transfer_id::text, status FROM holds")
		return err
	})
	if err != nil {
		return ledger, fmt.Errorf("read accounts_db: %w", err)
	}
	return ledger, nil
}

func ReadTransfers(ctx context.Context, transfers *pgx.Conn) ([]audit.Transfer, error) {
	rows, err := list[audit.Transfer](ctx, transfers, `
		SELECT id::text, status, source_account_number, destination_account_number, amount_cents
		FROM transfers ORDER BY requested_at, id`)
	if err != nil {
		return nil, fmt.Errorf("read transfers_db: %w", err)
	}
	return rows, nil
}

func CountUnfinished(ctx context.Context, transfers *pgx.Conn) (int, error) {
	var count int
	err := transfers.QueryRow(ctx,
		"SELECT count(*) FROM transfers WHERE status NOT IN ('COMPLETED', 'DECLINED', 'EXPIRED')").Scan(&count)
	if err != nil {
		return 0, fmt.Errorf("read transfers_db: %w", err)
	}
	return count, nil
}

type queryer interface {
	Query(ctx context.Context, sql string, arguments ...any) (pgx.Rows, error)
}

func list[T any](ctx context.Context, database queryer, sql string) ([]T, error) {
	rows, err := database.Query(ctx, sql)
	if err != nil {
		return nil, err
	}
	return pgx.CollectRows(rows, pgx.RowToStructByPos[T])
}
