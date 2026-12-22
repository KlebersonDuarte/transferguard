package store

import (
	"context"
	"errors"
	"fmt"
	"testing"

	"github.com/jackc/pgx/v5/pgconn"
)

func TestIsTemporary(t *testing.T) {
	tests := map[string]struct {
		err  error
		want bool
	}{
		"connection refused": {errors.New("connection refused"), true},
		"attempt timeout":    {context.DeadlineExceeded, true},
		"deadlock":           {&pgconn.PgError{Code: "40P01"}, true},
		"shutdown":           {&pgconn.PgError{Code: "57P01"}, true},
		"login refused":      {fmt.Errorf("connect: %w", &pgconn.PgError{Code: "28P01"}), true},
		"disk failure":       {&pgconn.PgError{Code: "58030"}, true},
		"read-only database": {&pgconn.PgError{Code: "25006"}, true},
		"invalid value":      {&pgconn.PgError{Code: "22001"}, false},
		"broken constraint":  {&pgconn.PgError{Code: "23514"}, false},
		"missing column":     {&pgconn.PgError{Code: "42703"}, false},
	}
	for name, test := range tests {
		t.Run(name, func(t *testing.T) {
			if got := IsTemporary(test.err); got != test.want {
				t.Errorf("got %t, want %t", got, test.want)
			}
		})
	}
}
