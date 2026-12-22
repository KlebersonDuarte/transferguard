package main

import (
	"context"
	"errors"
	"flag"
	"fmt"
	"net"
	"net/url"
	"os"
	"slices"
	"time"

	"github.com/jackc/pgx/v5"

	"github.com/KlebersonDuarte/transferguard/tools/auditor/internal/audit"
	"github.com/KlebersonDuarte/transferguard/tools/auditor/internal/source"
)

const (
	exitDifferences = 1
	exitNotChecked  = 2

	readTimeout   = time.Minute
	shownProblems = 10
)

var errDifferences = errors.New("the data is not consistent")

func main() {
	live := flag.Bool("live", false, "check only the ledger, while transfers are running")
	wait := flag.Duration("wait", 2*time.Minute, "how long to wait for unfinished transfers")
	flag.Parse()

	err := run(context.Background(), *live, *wait)
	if errors.Is(err, errDifferences) {
		os.Exit(exitDifferences)
	}
	if err != nil {
		fmt.Fprintln(os.Stderr, "Audit not finished:", err)
		os.Exit(exitNotChecked)
	}
}

func run(parent context.Context, live bool, wait time.Duration) error {
	ctx, cancel := context.WithTimeout(parent, wait+readTimeout)
	defer cancel()
	accounts, err := connect(ctx, "accounts_db")
	if err != nil {
		return err
	}
	defer closeQuietly(accounts)

	if live {
		ledger, err := source.ReadLedger(ctx, accounts)
		if err != nil {
			return err
		}
		return report(audit.CheckLedger(ledger))
	}

	transfers, err := connect(ctx, "transfers_db")
	if err != nil {
		return err
	}
	defer closeQuietly(transfers)
	if err := waitForOutcomes(ctx, transfers, wait); err != nil {
		return err
	}
	requested, err := source.ReadTransfers(ctx, transfers)
	if err != nil {
		return err
	}
	ledger, err := source.ReadLedger(ctx, accounts)
	if err != nil {
		return err
	}
	afterwards, err := source.ReadTransfers(ctx, transfers)
	if err != nil {
		return err
	}
	if !slices.Equal(requested, afterwards) {
		return errors.New("transfers changed during the audit, stop the traffic or use -live")
	}
	summarize(requested)
	return report(append(audit.CheckLedger(ledger), audit.CheckTransfers(ledger, requested)...))
}

func connect(ctx context.Context, database string) (*pgx.Conn, error) {
	address := url.URL{
		Scheme:   "postgres",
		User:     url.UserPassword("auditor", os.Getenv("AUDITOR_PASSWORD")),
		Host:     net.JoinHostPort(os.Getenv("DB_HOST"), "5432"),
		Path:     database,
		RawQuery: "connect_timeout=5",
	}
	connection, err := pgx.Connect(ctx, address.String())
	if err != nil {
		return nil, fmt.Errorf("connect to %s: %w", database, err)
	}
	return connection, nil
}

func closeQuietly(connection *pgx.Conn) {
	_ = connection.Close(context.Background())
}

func waitForOutcomes(ctx context.Context, transfers *pgx.Conn, limit time.Duration) error {
	started := time.Now()
	for {
		unfinished, err := source.CountUnfinished(ctx, transfers)
		if err != nil {
			return err
		}
		waited := time.Since(started)
		if unfinished == 0 || waited >= limit {
			fmt.Printf("Waited %s, %d transfers unfinished\n", waited.Round(time.Second), unfinished)
			return nil
		}
		time.Sleep(time.Second)
	}
}

func summarize(transfers []audit.Transfer) {
	counts := map[string]int{}
	for _, transfer := range transfers {
		counts[transfer.Status]++
	}
	fmt.Printf("%d transfers: %d completed, %d declined, %d expired\n",
		len(transfers), counts["COMPLETED"], counts["DECLINED"], counts["EXPIRED"])
}

func report(results []audit.Result) error {
	var verdict error
	for _, result := range results {
		if len(result.Problems) == 0 {
			fmt.Printf("ok    %s\n", result.Rule)
			continue
		}
		verdict = errDifferences
		fmt.Printf("FAIL  %s (%d)\n", result.Rule, len(result.Problems))
		for _, problem := range result.Problems[:min(len(result.Problems), shownProblems)] {
			fmt.Printf("      %s\n", problem)
		}
	}
	return verdict
}
