package health

import (
	"context"
	"log/slog"
	"net/http"
	"time"
)

func NewServer(address string, ping func(context.Context) error) *http.Server {
	mux := http.NewServeMux()
	mux.HandleFunc("GET /health/live", func(http.ResponseWriter, *http.Request) {})
	mux.HandleFunc("GET /health/ready", func(w http.ResponseWriter, r *http.Request) {
		ctx, cancel := context.WithTimeout(r.Context(), 2*time.Second)
		defer cancel()
		if err := ping(ctx); err != nil {
			slog.Warn("Database unavailable", "error", err)
			w.WriteHeader(http.StatusServiceUnavailable)
		}
	})
	return &http.Server{Addr: address, Handler: mux, ReadHeaderTimeout: 5 * time.Second}
}
