package config

import (
	"errors"
	"fmt"
	"net"
	"net/url"
	"os"
	"strconv"
	"strings"
	"time"

	"github.com/KlebersonDuarte/transferguard/risk-service/internal/risk"
)

type Config struct {
	OwnerURL string
	AppURL   string
	Brokers  []string
	Policy   risk.Policy
}

func Load() (Config, error) {
	var env environment
	config := Config{
		OwnerURL: databaseURL("risk_owner", env.required("DB_OWNER_PASSWORD")),
		AppURL:   databaseURL("risk_app", env.required("DB_APP_PASSWORD")),
		Brokers:  strings.Split(text("KAFKA_BOOTSTRAP_SERVERS", "localhost:9092"), ","),
		Policy: risk.Policy{
			AmountLimitCents: int64(env.integer("RISK_AMOUNT_LIMIT_CENTS", 500_000)),
			NightLimitCents:  int64(env.integer("RISK_NIGHT_LIMIT_CENTS", 100_000)),
			NightStartHour:   env.hour("RISK_NIGHT_START_HOUR", 20),
			NightEndHour:     env.hour("RISK_NIGHT_END_HOUR", 6),
			Location:         env.location("RISK_TIME_ZONE", "America/Sao_Paulo"),
			FrequencyLimit:   env.integer("RISK_FREQUENCY_LIMIT", 5),
			FrequencyWindow:  env.duration("RISK_FREQUENCY_WINDOW", 10*time.Minute),
		},
	}
	return config, errors.Join(env.problems...)
}

func databaseURL(user, password string) string {
	address := url.URL{
		Scheme:   "postgres",
		User:     url.UserPassword(user, password),
		Host:     net.JoinHostPort(text("DB_HOST", "localhost"), text("DB_PORT", "5432")),
		Path:     "risk_db",
		RawQuery: "connect_timeout=5&idle_in_transaction_session_timeout=60s",
	}
	return address.String()
}

func text(name, fallback string) string {
	if value := os.Getenv(name); value != "" {
		return value
	}
	return fallback
}

type environment struct {
	problems []error
}

func (e *environment) reject(name, expected string) {
	e.problems = append(e.problems, fmt.Errorf("%s must be %s", name, expected))
}

func (e *environment) required(name string) string {
	value := os.Getenv(name)
	if value == "" {
		e.reject(name, "set")
	}
	return value
}

func (e *environment) integer(name string, fallback int) int {
	value, err := strconv.Atoi(text(name, strconv.Itoa(fallback)))
	if err != nil || value < 0 {
		e.reject(name, "a non-negative integer")
	}
	return value
}

func (e *environment) hour(name string, fallback int) int {
	value := e.integer(name, fallback)
	if value > 23 {
		e.reject(name, "an hour from 0 to 23")
	}
	return value
}

func (e *environment) duration(name string, fallback time.Duration) time.Duration {
	value, err := time.ParseDuration(text(name, fallback.String()))
	if err != nil || value <= 0 {
		e.reject(name, "a positive duration")
	}
	return value
}

func (e *environment) location(name, fallback string) *time.Location {
	value, err := time.LoadLocation(text(name, fallback))
	if err != nil {
		e.reject(name, "a known time zone")
	}
	return value
}
