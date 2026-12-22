//go:build integration

package store

import (
	"context"
	"slices"
	"sync"
	"sync/atomic"
	"testing"
	"time"
	_ "time/tzdata"

	"github.com/google/uuid"
	"github.com/jackc/pgx/v5/pgxpool"

	"github.com/KlebersonDuarte/transferguard/risk-service/internal/config"
	"github.com/KlebersonDuarte/transferguard/risk-service/internal/risk"
)

var noon = time.Date(2026, 12, 22, 15, 0, 0, 0, time.UTC)

func newStore(t *testing.T) *Store {
	t.Helper()
	settings, err := config.Load()
	if err != nil {
		t.Fatal(err)
	}
	if err := Migrate(t.Context(), settings.OwnerURL); err != nil {
		t.Fatal(err)
	}
	pool, err := pgxpool.New(context.Background(), settings.AppURL)
	if err != nil {
		t.Fatal(err)
	}
	t.Cleanup(pool.Close)
	return New(pool, settings.Policy)
}

func newAccount() string {
	return uuid.NewString()[:18]
}

func request(account string, requestedAt time.Time) risk.Transfer {
	return risk.Transfer{ID: uuid.New(), SourceAccount: account, AmountCents: 1, RequestedAt: requestedAt}
}

func assess(t *testing.T, store *Store, transfer risk.Transfer) risk.Decision {
	t.Helper()
	decision, err := store.Assess(t.Context(), transfer)
	if err != nil {
		t.Fatal(err)
	}
	return decision
}

func TestRepeatedRequestReturnsTheStoredDecision(t *testing.T) {
	store, account := newStore(t), newAccount()
	first := request(account, noon)
	assess(t, store, first)
	for range 4 {
		assess(t, store, request(account, noon))
	}
	sixth := request(account, noon)

	if decision := assess(t, store, sixth); !slices.Equal(decision.Reasons, []string{risk.FrequencyLimitExceeded}) {
		t.Fatalf("sixth request: %v", decision.Reasons)
	}
	if !assess(t, store, first).Approved() {
		t.Error("the first decision changed")
	}
	if assess(t, store, sixth).Approved() {
		t.Error("the sixth decision changed")
	}
}

func TestSimultaneousRequestsRespectTheFrequencyLimit(t *testing.T) {
	store, account := newStore(t), newAccount()
	var approved atomic.Int32
	var requests sync.WaitGroup
	for i := range 40 {
		requests.Go(func() {
			decision, err := store.Assess(t.Context(), request(account, noon.Add(-time.Duration(i)*time.Second)))
			if err != nil {
				t.Error(err)
			}
			if decision.Approved() {
				approved.Add(1)
			}
		})
	}
	requests.Wait()

	if approved.Load() != 5 {
		t.Errorf("approved %d requests, want 5", approved.Load())
	}
}

func TestFrequencyWindow(t *testing.T) {
	tests := map[string]struct {
		age      time.Duration
		approved bool
	}{
		"inside the window":        {10*time.Minute - time.Microsecond, false},
		"exactly ten minutes away": {10 * time.Minute, true},
		"delayed message":          {-time.Minute, false},
	}
	for name, test := range tests {
		t.Run(name, func(t *testing.T) {
			store, account := newStore(t), newAccount()
			for range 5 {
				assess(t, store, request(account, noon.Add(-test.age)))
			}
			if got := assess(t, store, request(account, noon)).Approved(); got != test.approved {
				t.Errorf("approved = %t, want %t", got, test.approved)
			}
			if !assess(t, store, request(newAccount(), noon)).Approved() {
				t.Error("another account was affected")
			}
		})
	}
}

func TestDecisionsCannotBeChanged(t *testing.T) {
	store := newStore(t)
	for _, statement := range []string{
		"UPDATE assessments SET decision = 'APPROVED'",
		"DELETE FROM assessments",
		"DROP TABLE assessments",
	} {
		_, err := store.pool.Exec(t.Context(), statement)
		if err == nil || IsTemporary(err) {
			t.Errorf("%q: %v", statement, err)
		}
	}
}
