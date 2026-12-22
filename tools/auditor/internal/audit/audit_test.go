package audit

import (
	"strings"
	"testing"
)

func consistentLedger() Ledger {
	return Ledger{
		Accounts: []Account{
			{Number: "100001", BalanceCents: 900, EntriesCents: 900},
			{Number: "100002", BalanceCents: 100, ReservedCents: 30, EntriesCents: 100, HeldCents: 30},
		},
		Entries: []Entry{{"paid", "100001", -100}, {"paid", "100002", 100}},
		Holds:   []Hold{{"paid", "SETTLED"}, {"refused", "RELEASED"}, {"late", "RELEASED"}},
	}
}

func consistentTransfers() []Transfer {
	return []Transfer{
		{"paid", "COMPLETED", "100001", "100002", 100},
		{"refused", "DECLINED", "100001", "100002", 50},
		{"late", "EXPIRED", "100001", "100002", 50},
		{"without-hold", "DECLINED", "100001", "100002", 50},
	}
}

func problems(results []Result) []string {
	var all []string
	for _, result := range results {
		all = append(all, result.Problems...)
	}
	return all
}

func expectProblem(t *testing.T, results []Result, want string) {
	t.Helper()
	found := problems(results)
	if len(found) != 1 || !strings.Contains(found[0], want) {
		t.Errorf("problems = %q, want one containing %q", found, want)
	}
}

func TestConsistentData(t *testing.T) {
	ledger := consistentLedger()
	results := append(CheckLedger(ledger), CheckTransfers(ledger, consistentTransfers())...)
	if found := problems(results); len(found) > 0 {
		t.Errorf("unexpected problems: %q", found)
	}
	if len(results) != 7 {
		t.Errorf("%d rules checked, want 7", len(results))
	}
}

func TestLedgerProblems(t *testing.T) {
	tests := map[string]struct {
		change func(*Ledger)
		want   string
	}{
		"unbalanced posting": {func(l *Ledger) { l.Unbalanced = []Posting{{"p1", 5}} }, "posting p1 adds up to 5"},
		"money created":      {func(l *Ledger) { l.TotalCents = 7 }, "the ledger adds up to 7"},
		"changed balance":    {func(l *Ledger) { l.Accounts[0].BalanceCents = 901 }, "account 100001 has 901"},
		"stuck reservation":  {func(l *Ledger) { l.Accounts[1].HeldCents = 0 }, "account 100002 reserves 30"},
	}
	for name, test := range tests {
		t.Run(name, func(t *testing.T) {
			ledger := consistentLedger()
			test.change(&ledger)
			expectProblem(t, CheckLedger(ledger), test.want)
		})
	}
}

func TestTransferProblems(t *testing.T) {
	tests := map[string]struct {
		change func(*Ledger, []Transfer)
		want   string
	}{
		"unfinished": {func(_ *Ledger, t []Transfer) { t[1].Status = "RELEASING" }, "refused is still RELEASING"},
		"completed without moving money": {
			func(l *Ledger, _ []Transfer) { l.Entries = nil }, "the ledger has no entries"},
		"moved twice": {
			func(l *Ledger, _ []Transfer) { l.Entries = append(l.Entries, l.Entries...) }, "paid should move 100"},
		"moved another amount": {
			func(_ *Ledger, t []Transfer) { t[0].AmountCents = 99 }, "paid should move 99"},
		"moved to another account": {
			func(l *Ledger, _ []Transfer) { l.Entries[1].AccountNumber = "100003" }, "100 in 100003"},
		"completed without settling": {
			func(l *Ledger, _ []Transfer) { l.Holds[0].Status = "ACTIVE" }, `its reservation is "ACTIVE"`},
		"declined but moved": {
			func(l *Ledger, _ []Transfer) { l.Entries = append(l.Entries, Entry{"refused", "100001", -50}) },
			"refused is DECLINED, but the ledger has -50"},
		"expired but still reserved": {
			func(l *Ledger, _ []Transfer) { l.Holds[2].Status = "ACTIVE" }, "late is EXPIRED, but its reservation is ACTIVE"},
		"entries of an unknown transfer": {
			func(l *Ledger, _ []Transfer) { l.Entries = append(l.Entries, Entry{"ghost", "100001", -1}) },
			"ghost has ledger entries"},
		"reservation of an unknown transfer": {
			func(l *Ledger, _ []Transfer) { l.Holds = append(l.Holds, Hold{"ghost", "ACTIVE"}) }, "ghost holds money"},
	}
	for name, test := range tests {
		t.Run(name, func(t *testing.T) {
			ledger, transfers := consistentLedger(), consistentTransfers()
			test.change(&ledger, transfers)
			expectProblem(t, CheckTransfers(ledger, transfers), test.want)
		})
	}
}
