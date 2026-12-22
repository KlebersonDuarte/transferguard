package store

import (
	"context"
	"errors"
	"slices"

	"github.com/jackc/pgx/v5"
	"github.com/jackc/pgx/v5/pgconn"
	"github.com/jackc/pgx/v5/pgxpool"

	"github.com/KlebersonDuarte/transferguard/risk-service/internal/risk"
)

type Store struct {
	pool   *pgxpool.Pool
	policy risk.Policy
}

func New(pool *pgxpool.Pool, policy risk.Policy) *Store {
	return &Store{pool: pool, policy: policy}
}

func (s *Store) Assess(ctx context.Context, transfer risk.Transfer) (risk.Decision, error) {
	var decision risk.Decision
	err := pgx.BeginFunc(ctx, s.pool, func(tx pgx.Tx) error {
		if err := lockAccount(ctx, tx, transfer.SourceAccount); err != nil {
			return err
		}
		stored, err := find(ctx, tx, transfer)
		if err == nil {
			decision = stored
			return nil
		}
		if !errors.Is(err, pgx.ErrNoRows) {
			return err
		}
		recent, err := s.countRecent(ctx, tx, transfer)
		if err != nil {
			return err
		}
		decision = s.policy.Evaluate(transfer, recent)
		return insert(ctx, tx, transfer, decision)
	})
	return decision, err
}

func (s *Store) Ping(ctx context.Context) error {
	return s.pool.Ping(ctx)
}

func IsTemporary(err error) bool {
	var failure *pgconn.PgError
	if !errors.As(err, &failure) {
		return true
	}
	temporary := []string{"08", "25", "28", "40", "53", "57", "58"}
	return slices.Contains(temporary, failure.Code[:2])
}

func lockAccount(ctx context.Context, tx pgx.Tx, account string) error {
	_, err := tx.Exec(ctx, "SELECT pg_advisory_xact_lock(hashtextextended($1, 0))", account)
	return err
}

func find(ctx context.Context, tx pgx.Tx, transfer risk.Transfer) (risk.Decision, error) {
	var decision risk.Decision
	err := tx.QueryRow(ctx, "SELECT reason_codes FROM assessments WHERE transfer_id = $1", transfer.ID).
		Scan(&decision.Reasons)
	return decision, err
}

func (s *Store) countRecent(ctx context.Context, tx pgx.Tx, transfer risk.Transfer) (int, error) {
	if !s.policy.LimitsFrequency() {
		return 0, nil
	}
	var count int
	err := tx.QueryRow(ctx, `
		SELECT count(*) FROM assessments
		WHERE source_account_number = $1 AND requested_at > $2 AND requested_at < $3`,
		transfer.SourceAccount, transfer.RequestedAt.Add(-s.policy.FrequencyWindow),
		transfer.RequestedAt.Add(s.policy.FrequencyWindow)).
		Scan(&count)
	return count, err
}

func insert(ctx context.Context, tx pgx.Tx, transfer risk.Transfer, decision risk.Decision) error {
	outcome := "DECLINED"
	if decision.Approved() {
		outcome = "APPROVED"
	}
	_, err := tx.Exec(ctx, `
		INSERT INTO assessments
			(transfer_id, source_account_number, amount_cents, requested_at, decision, reason_codes)
		VALUES ($1, $2, $3, $4, $5, $6)`,
		transfer.ID, transfer.SourceAccount, transfer.AmountCents, transfer.RequestedAt, outcome, decision.Reasons)
	return err
}
