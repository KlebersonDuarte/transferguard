package config

import (
	"strings"
	"testing"
	"time"
	_ "time/tzdata"
)

func setPasswords(t *testing.T) {
	t.Helper()
	t.Setenv("DB_OWNER_PASSWORD", "owner")
	t.Setenv("DB_APP_PASSWORD", "p@ss/word")
}

func TestDefaultsFollowTheBusinessRules(t *testing.T) {
	setPasswords(t)
	t.Setenv("DB_HOST", "postgres")

	config, err := Load()
	if err != nil {
		t.Fatal(err)
	}

	policy := config.Policy
	if policy.AmountLimitCents != 500_000 || policy.NightLimitCents != 100_000 ||
		policy.NightStartHour != 20 || policy.NightEndHour != 6 ||
		policy.Location.String() != "America/Sao_Paulo" ||
		policy.FrequencyLimit != 5 || policy.FrequencyWindow != 10*time.Minute {
		t.Errorf("unexpected policy: %+v", policy)
	}
	if want := "postgres://risk_app:p%40ss%2Fword@postgres:5432/risk_db?connect_timeout=5&idle_in_transaction_session_timeout=60s"; config.AppURL != want {
		t.Errorf("got %s, want %s", config.AppURL, want)
	}
}

func TestEveryInvalidSettingIsReported(t *testing.T) {
	setPasswords(t)
	invalid := map[string]string{
		"DB_APP_PASSWORD":         "",
		"RISK_AMOUNT_LIMIT_CENTS": "-1",
		"RISK_NIGHT_LIMIT_CENTS":  "many",
		"RISK_NIGHT_START_HOUR":   "24",
		"RISK_TIME_ZONE":          "Nowhere/City",
		"RISK_FREQUENCY_WINDOW":   "0s",
	}
	for name, value := range invalid {
		t.Setenv(name, value)
	}

	_, err := Load()
	if err == nil {
		t.Fatal("invalid settings were accepted")
	}

	for name := range invalid {
		if !strings.Contains(err.Error(), name) {
			t.Errorf("%s is missing from: %v", name, err)
		}
	}
}
