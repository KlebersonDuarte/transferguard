package health

import (
	"context"
	"errors"
	"net/http"
	"net/http/httptest"
	"testing"
)

func TestReadinessFollowsTheDatabase(t *testing.T) {
	tests := map[string]struct {
		path     string
		database error
		want     int
	}{
		"ready":                    {"/health/ready", nil, http.StatusOK},
		"database down":            {"/health/ready", errors.New("down"), http.StatusServiceUnavailable},
		"alive without a database": {"/health/live", errors.New("down"), http.StatusOK},
	}
	for name, test := range tests {
		t.Run(name, func(t *testing.T) {
			server := NewServer("", func(context.Context) error { return test.database })
			response := httptest.NewRecorder()

			server.Handler.ServeHTTP(response, httptest.NewRequest(http.MethodGet, test.path, nil))

			if response.Code != test.want {
				t.Errorf("got %d, want %d", response.Code, test.want)
			}
		})
	}
}
