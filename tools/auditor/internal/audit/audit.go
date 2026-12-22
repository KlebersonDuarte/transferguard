package audit

import (
	"fmt"
	"maps"
	"slices"
)

type Account struct {
	Number        string
	BalanceCents  int64
	ReservedCents int64
	EntriesCents  int64
	HeldCents     int64
}

type Posting struct {
	ID       string
	SumCents int64
}

type Entry struct {
	TransferID    string
	AccountNumber string
	AmountCents   int64
}

type Hold struct {
	TransferID string
	Status     string
}

type Transfer struct {
	ID          string
	Status      string
	Source      string
	Destination string
	AmountCents int64
}

type Ledger struct {
	TotalCents int64
	Unbalanced []Posting
	Accounts   []Account
	Entries    []Entry
	Holds      []Hold
}

type Result struct {
	Rule     string
	Problems []string
}

func CheckLedger(ledger Ledger) []Result {
	return []Result{
		checkPostings(ledger),
		checkBalances(ledger.Accounts),
		checkReservations(ledger.Accounts),
	}
}

func CheckTransfers(ledger Ledger, transfers []Transfer) []Result {
	entries := map[string][]Entry{}
	for _, entry := range ledger.Entries {
		entries[entry.TransferID] = append(entries[entry.TransferID], entry)
	}
	holds := map[string]string{}
	for _, hold := range ledger.Holds {
		holds[hold.TransferID] = hold.Status
	}
	known := map[string]bool{}

	finished := Result{Rule: "every transfer has a final outcome"}
	completed := Result{Rule: "completed transfers moved the money exactly once"}
	returned := Result{Rule: "declined and expired transfers moved nothing"}
	for _, transfer := range transfers {
		known[transfer.ID] = true
		switch transfer.Status {
		case "COMPLETED":
			completed.add(transfer.ID, completionProblem(transfer, holds[transfer.ID], entries[transfer.ID]))
		case "DECLINED", "EXPIRED":
			returned.add(transfer.ID, returnProblem(transfer, holds[transfer.ID], entries[transfer.ID]))
		default:
			finished.add(transfer.ID, "is still "+transfer.Status)
		}
	}

	origin := Result{Rule: "all money movements belong to a known transfer"}
	for _, id := range slices.Sorted(maps.Keys(entries)) {
		if !known[id] {
			origin.add(id, "has ledger entries but does not exist")
		}
	}
	for _, id := range slices.Sorted(maps.Keys(holds)) {
		if !known[id] && holds[id] == "ACTIVE" {
			origin.add(id, "holds money but does not exist")
		}
	}
	return []Result{finished, completed, returned, origin}
}

func (r *Result) add(subject, problem string) {
	if problem != "" {
		r.Problems = append(r.Problems, subject+" "+problem)
	}
}

func checkPostings(ledger Ledger) Result {
	result := Result{Rule: "every posting and the whole ledger add up to zero"}
	for _, posting := range ledger.Unbalanced {
		result.add("posting "+posting.ID, fmt.Sprintf("adds up to %d", posting.SumCents))
	}
	if ledger.TotalCents != 0 {
		result.add("the ledger", fmt.Sprintf("adds up to %d", ledger.TotalCents))
	}
	return result
}

func checkBalances(accounts []Account) Result {
	result := Result{Rule: "every balance equals the sum of its entries"}
	for _, account := range accounts {
		if account.BalanceCents != account.EntriesCents {
			result.add("account "+account.Number,
				fmt.Sprintf("has %d but its entries add up to %d", account.BalanceCents, account.EntriesCents))
		}
	}
	return result
}

func checkReservations(accounts []Account) Result {
	result := Result{Rule: "every reserved amount equals the active reservations"}
	for _, account := range accounts {
		if account.ReservedCents != account.HeldCents {
			result.add("account "+account.Number,
				fmt.Sprintf("reserves %d but its active reservations add up to %d", account.ReservedCents, account.HeldCents))
		}
	}
	return result
}

func completionProblem(transfer Transfer, hold string, entries []Entry) string {
	if hold != "SETTLED" {
		return fmt.Sprintf("is completed but its reservation is %q", hold)
	}
	debit := Entry{transfer.ID, transfer.Source, -transfer.AmountCents}
	credit := Entry{transfer.ID, transfer.Destination, transfer.AmountCents}
	if len(entries) != 2 || !slices.Contains(entries, debit) || !slices.Contains(entries, credit) {
		return fmt.Sprintf("should move %d from %s to %s, but the ledger has %s",
			transfer.AmountCents, transfer.Source, transfer.Destination, describe(entries))
	}
	return ""
}

func returnProblem(transfer Transfer, hold string, entries []Entry) string {
	if len(entries) > 0 {
		return fmt.Sprintf("is %s, but the ledger has %s", transfer.Status, describe(entries))
	}
	if hold == "ACTIVE" || hold == "SETTLED" {
		return fmt.Sprintf("is %s, but its reservation is %s", transfer.Status, hold)
	}
	return ""
}

func describe(entries []Entry) string {
	if len(entries) == 0 {
		return "no entries"
	}
	text := ""
	for i, entry := range entries {
		if i > 0 {
			text += ", "
		}
		text += fmt.Sprintf("%d in %s", entry.AmountCents, entry.AccountNumber)
	}
	return text
}
