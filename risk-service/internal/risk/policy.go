package risk

import (
	"time"

	"github.com/google/uuid"
)

const (
	AmountLimitExceeded    = "AMOUNT_LIMIT_EXCEEDED"
	NightLimitExceeded     = "NIGHT_LIMIT_EXCEEDED"
	FrequencyLimitExceeded = "FREQUENCY_LIMIT_EXCEEDED"
)

type Transfer struct {
	ID            uuid.UUID
	SourceAccount string
	AmountCents   int64
	RequestedAt   time.Time
}

type Decision struct {
	Reasons []string
}

func (d Decision) Approved() bool {
	return len(d.Reasons) == 0
}

type Policy struct {
	AmountLimitCents int64
	NightLimitCents  int64
	NightStartHour   int
	NightEndHour     int
	Location         *time.Location
	FrequencyLimit   int
	FrequencyWindow  time.Duration
}

func (p Policy) Evaluate(transfer Transfer, recentRequests int) Decision {
	reasons := []string{}
	if transfer.AmountCents > p.AmountLimitCents {
		reasons = append(reasons, AmountLimitExceeded)
	}
	if transfer.AmountCents > p.NightLimitCents && p.isNight(transfer.RequestedAt) {
		reasons = append(reasons, NightLimitExceeded)
	}
	if p.LimitsFrequency() && recentRequests >= p.FrequencyLimit {
		reasons = append(reasons, FrequencyLimitExceeded)
	}
	return Decision{Reasons: reasons}
}

func (p Policy) LimitsFrequency() bool {
	return p.FrequencyLimit > 0
}

func (p Policy) isNight(moment time.Time) bool {
	hour := moment.In(p.Location).Hour()
	if p.NightStartHour > p.NightEndHour {
		return hour >= p.NightStartHour || hour < p.NightEndHour
	}
	return hour >= p.NightStartHour && hour < p.NightEndHour
}
