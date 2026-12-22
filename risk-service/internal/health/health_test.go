package health

import (
	"context"
	"errors"
	"net/http"
	"net/http/httptest"
	"testing"
)

func TestReadinessFollowsTheDependencies(t *testing.T) {
	tests := map[string]struct {
		path     string
		database error
		kafka    error
		want     int
	}{
		"ready":                    {"/health/ready", nil, nil, http.StatusOK},
		"database down":            {"/health/ready", errors.New("down"), nil, http.StatusServiceUnavailable},
		"Kafka down":               {"/health/ready", nil, errors.New("down"), http.StatusServiceUnavailable},
		"alive without them":       {"/health/live", errors.New("down"), errors.New("down"), http.StatusOK},
	}
	for name, test := range tests {
		t.Run(name, func(t *testing.T) {
			server := NewServer("",
				func(context.Context) error { return test.database },
				func(context.Context) error { return test.kafka })
			response := httptest.NewRecorder()

			server.Handler.ServeHTTP(response, httptest.NewRequest(http.MethodGet, test.path, nil))

			if response.Code != test.want {
				t.Errorf("got %d, want %d", response.Code, test.want)
			}
		})
	}
}
