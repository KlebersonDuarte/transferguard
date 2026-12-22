#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."

accounts="http://127.0.0.1:8081"
transfers="http://127.0.0.1:8082"

token=$(bash scripts/login.sh ana)

field() {
  sed -nE "s/.*\"$1\":\"?([^\",}]+).*/\1/p" | head -1
}

balance() {
  curl -sS -H "Authorization: Bearer $token" "$accounts/api/v1/accounts/100001" | field availableCents
}

status() {
  curl -sS -H "Authorization: Bearer $token" "$transfers/api/v1/transfers/$id" | field status
}

fail() {
  printf 'FAIL  %s\n' "$1"
  exit 1
}

trap 'docker compose start risk-service > /dev/null 2>&1' EXIT
docker compose stop risk-service > /dev/null 2>&1
before=$(balance)

id=$(curl -sS -X POST "$transfers/api/v1/transfers" \
  -H "Authorization: Bearer $token" -H "Idempotency-Key: outage-$(date +%s)" \
  -H "Content-Type: application/json" \
  -d '{"sourceAccountNumber":"100001","destinationAccountNumber":"100002","amountCents":1000}' \
  | field id)

sleep 5
[[ $(status) == PENDING_RISK ]] || fail "expected PENDING_RISK, found $(status)"
(($(balance) == before - 1000)) || fail "the money was not reserved"
printf 'ok    money reserved while risk-service is stopped\n'

for _ in {1..40}; do
  [[ $(status) == EXPIRED ]] && break
  sleep 1
done
[[ $(status) == EXPIRED ]] || fail "expected EXPIRED, found $(status)"
(($(balance) == before)) || fail "the money was not returned"
printf 'ok    transfer expired and the money returned\n'

docker compose up -d --no-deps --wait risk-service > /dev/null 2>&1
sleep 5
[[ $(status) == EXPIRED ]] || fail "a late answer changed the outcome to $(status)"
(($(balance) == before)) || fail "a late answer moved money"
printf 'ok    late answer changed nothing\n'
