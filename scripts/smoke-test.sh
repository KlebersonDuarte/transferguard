#!/usr/bin/env bash
# Checks a running stack through HTTP. Usage: bash scripts/smoke-test.sh
set -euo pipefail

accounts="http://127.0.0.1:8081"

# expect <description> <status> <text in body> <curl arguments...>
expect() {
  local description=$1 status=$2 text=$3
  shift 3
  local response
  response=$(curl -sS --max-time 10 -w '\n%{http_code}' "$@")
  if [[ "${response##*$'\n'}" != "$status" || "$response" != *"$text"* ]]; then
    printf 'FAIL  %s\nExpected %s containing %s, received:\n%s\n' \
      "$description" "$status" "$text" "$response"
    exit 1
  fi
  printf 'ok    %s\n' "$description"
}

expect "service is ready" 200 '"UP"' "$accounts/actuator/health/readiness"
expect "customer sees the balance" 200 '"availableCents":250000' \
  -H "X-Customer-Id: ana" "$accounts/api/v1/accounts/100001"
expect "customer sees the statement" 200 '"balanceAfterCents":250000' \
  -H "X-Customer-Id: ana" "$accounts/api/v1/accounts/100001/entries"
expect "foreign account is not found" 404 '"NOT_FOUND"' \
  -H "X-Customer-Id: ana" "$accounts/api/v1/accounts/100002"
expect "customer is required" 400 '"INVALID_REQUEST"' "$accounts/api/v1/accounts"
expect "API is documented" 200 '/api/v1/accounts/{number}/entries' "$accounts/v3/api-docs"
expect "Swagger UI opens" 200 'swagger-ui' -L "$accounts/swagger-ui.html"
