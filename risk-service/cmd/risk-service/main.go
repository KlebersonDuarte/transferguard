package main

import (
	"context"
	"errors"
	"fmt"
	"log/slog"
	"net/http"
	"os"
	"os/signal"
	"syscall"
	"time"
	_ "time/tzdata"

	"github.com/jackc/pgx/v5/pgxpool"

	"github.com/KlebersonDuarte/transferguard/risk-service/internal/config"
	"github.com/KlebersonDuarte/transferguard/risk-service/internal/health"
	"github.com/KlebersonDuarte/transferguard/risk-service/internal/messaging"
	"github.com/KlebersonDuarte/transferguard/risk-service/internal/store"
	"github.com/KlebersonDuarte/transferguard/risk-service/internal/telemetry"
)

const (
	startupTimeout  = 30 * time.Second
	shutdownTimeout = 5 * time.Second
)

func main() {
	ctx, stop := signal.NotifyContext(context.Background(), os.Interrupt, syscall.SIGTERM)
	defer stop()
	if err := run(ctx); err != nil {
		slog.Error("risk-service stopped", "error", err)
		os.Exit(1)
	}
}

func run(parent context.Context) error {
	settings, err := config.Load()
	if err != nil {
		return err
	}
	ctx, cancel := context.WithCancel(parent)
	defer cancel()
	startup, cancelStartup := context.WithTimeout(ctx, startupTimeout)
	defer cancelStartup()

	stopTelemetry, err := telemetry.Start(startup, "risk-service")
	if err != nil {
		return err
	}
	defer sendPendingTraces(stopTelemetry)

	if err := store.Migrate(startup, settings.OwnerURL); err != nil {
		return err
	}
	pool, err := pgxpool.New(ctx, settings.AppURL)
	if err != nil {
		return fmt.Errorf("create database pool: %w", err)
	}
	defer pool.Close()

	assessments := store.New(pool, settings.Policy)
	consumer, err := messaging.NewConsumer(settings.Brokers, assessments)
	if err != nil {
		return err
	}
	if err := consumer.CreateTopics(startup); err != nil {
		return err
	}

	server := health.NewServer(":8083", assessments.Ping, consumer.Ping)
	serverStopped := make(chan error, 1)
	go func() {
		defer cancel()
		serverStopped <- server.ListenAndServe()
	}()

	slog.Info("risk-service started")
	consumerErr := consumer.Run(ctx)

	if err := server.Close(); err != nil {
		return err
	}
	if err := <-serverStopped; !errors.Is(err, http.ErrServerClosed) {
		return fmt.Errorf("health server: %w", err)
	}
	return consumerErr
}

func sendPendingTraces(stop func(context.Context) error) {
	ctx, cancel := context.WithTimeout(context.Background(), shutdownTimeout)
	defer cancel()
	if err := stop(ctx); err != nil {
		slog.Warn("Last traces not sent", "error", err)
	}
}
