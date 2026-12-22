package health

import (
	"context"
	"log/slog"
	"net/http"
	"time"
)

func NewServer(address string, checks ...func(context.Context) error) *http.Server {
	mux := http.NewServeMux()
	mux.HandleFunc("GET /health/live", func(http.ResponseWriter, *http.Request) {})
	mux.HandleFunc("GET /health/ready", func(w http.ResponseWriter, r *http.Request) {
		ctx, cancel := context.WithTimeout(r.Context(), 2*time.Second)
		defer cancel()
		for _, check := range checks {
			if err := check(ctx); err != nil {
				slog.Warn("Not ready", "error", err)
				w.WriteHeader(http.StatusServiceUnavailable)
				return
			}
		}
	})
	return &http.Server{Addr: address, Handler: mux, ReadHeaderTimeout: 5 * time.Second}
}
