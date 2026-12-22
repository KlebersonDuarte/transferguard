package risk

import (
	"slices"
	"testing"
	"time"
	_ "time/tzdata"
)

func defaultPolicy(t *testing.T) Policy {
	t.Helper()
	location, err := time.LoadLocation("America/Sao_Paulo")
	if err != nil {
		t.Fatal(err)
	}
	return Policy{
		AmountLimitCents: 500_000,
		NightLimitCents:  100_000,
		NightStartHour:   20,
		NightEndHour:     6,
		Location:         location,
		FrequencyLimit:   5,
		FrequencyWindow:  10 * time.Minute,
	}
}

func TestEvaluate(t *testing.T) {
	const noon = "2026-12-22T12:00:00-03:00"
	tests := map[string]struct {
		amountCents int64
		requestedAt string
		recent      int
		want        []string
	}{
		"small amount":                {1, noon, 0, nil},
		"exactly the amount limit":    {500_000, noon, 0, nil},
		"one cent above the limit":    {500_001, noon, 0, []string{AmountLimitExceeded}},
		"last second of the day":      {100_001, "2026-12-22T19:59:59-03:00", 0, nil},
		"first second of the night":   {100_001, "2026-12-22T20:00:00-03:00", 0, []string{NightLimitExceeded}},
		"midnight":                    {100_001, "2026-12-22T00:00:00-03:00", 0, []string{NightLimitExceeded}},
		"last second of the night":    {100_001, "2026-12-22T05:59:59-03:00", 0, []string{NightLimitExceeded}},
		"first second of the morning": {100_001, "2026-12-22T06:00:00-03:00", 0, nil},
		"exactly the night limit":     {100_000, "2026-12-22T23:00:00-03:00", 0, nil},
		"night is local, not UTC":     {100_001, "2026-12-22T22:30:00Z", 0, nil},
		"UTC morning is still night":  {100_001, "2026-12-22T08:30:00Z", 0, []string{NightLimitExceeded}},
		"fifth request":               {1, noon, 4, nil},
		"sixth request":               {1, noon, 5, []string{FrequencyLimitExceeded}},
		"every broken rule is reported": {
			500_001, "2026-12-22T23:00:00-03:00", 9,
			[]string{AmountLimitExceeded, NightLimitExceeded, FrequencyLimitExceeded},
		},
	}
	for name, test := range tests {
		t.Run(name, func(t *testing.T) {
			requestedAt, err := time.Parse(time.RFC3339, test.requestedAt)
			if err != nil {
				t.Fatal(err)
			}
			transfer := Transfer{AmountCents: test.amountCents, RequestedAt: requestedAt}

			decision := defaultPolicy(t).Evaluate(transfer, test.recent)

			if !slices.Equal(decision.Reasons, test.want) {
				t.Errorf("got %v, want %v", decision.Reasons, test.want)
			}
			if decision.Approved() != (len(test.want) == 0) {
				t.Errorf("approved = %t with reasons %v", decision.Approved(), decision.Reasons)
			}
		})
	}
}

func TestFrequencyRuleCanBeDisabled(t *testing.T) {
	policy := defaultPolicy(t)
	policy.FrequencyLimit = 0

	if decision := policy.Evaluate(Transfer{AmountCents: 1}, 1_000); !decision.Approved() {
		t.Errorf("declined with %v", decision.Reasons)
	}
}

func TestNightWithinOneDay(t *testing.T) {
	policy := defaultPolicy(t)
	policy.NightStartHour, policy.NightEndHour = 1, 4
	at := func(hour int) Transfer {
		return Transfer{AmountCents: 100_001, RequestedAt: time.Date(2026, 12, 22, hour, 0, 0, 0, policy.Location)}
	}

	for hour, night := range map[int]bool{0: false, 1: true, 3: true, 4: false, 23: false} {
		if policy.Evaluate(at(hour), 0).Approved() == night {
			t.Errorf("hour %d: night should be %t", hour, night)
		}
	}
}
