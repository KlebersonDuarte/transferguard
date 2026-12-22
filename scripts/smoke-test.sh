#!/usr/bin/env bash
set -euo pipefail

accounts="http://127.0.0.1:8081"
transfers="http://127.0.0.1:8082"
key="smoke-$(date +%s)-$RANDOM"

expect() {
  local description=$1 status=$2 text=$3
  shift 3
  response=$(curl -sS --max-time 10 -w '\n%{http_code}' "$@")
  if [[ "${response##*$'\n'}" != "$status" || "$response" != *"$text"* ]]; then
    printf 'FAIL  %s\nExpected %s containing %s, received:\n%s\n' \
      "$description" "$status" "$text" "$response"
    exit 1
  fi
  printf 'ok    %s\n' "$description"
}

field() {
  sed -nE "s/.*\"$1\":\"?([^\",}]+).*/\1/p" <<<"$response" | head -1
}

balance() {
  response=$(curl -sS -H "X-Customer-Id: $1" "$accounts/api/v1/accounts/$2")
  field availableCents
}

submit() {
  local customer=${5:-ana} source=${6:-100001}
  expect "$1" "$2" '"id"' -X POST "$transfers/api/v1/transfers" \
    -H "X-Customer-Id: $customer" -H "Idempotency-Key: $3" -H "Content-Type: application/json" \
    -d "{\"sourceAccountNumber\":\"$source\",\"destinationAccountNumber\":\"100002\",\"amountCents\":$4}"
}

wait_for() {
  local id=$1 status=$2 customer=${3:-ana}
  for _ in {1..60}; do
    response=$(curl -sS -H "X-Customer-Id: $customer" "$transfers/api/v1/transfers/$id")
    [[ $(field status) == "$status" ]] && printf 'ok    transfer is %s\n' "$status" && return
    sleep 0.5
  done
  printf 'FAIL  transfer did not reach %s:\n%s\n' "$status" "$response"
  exit 1
}

expect "accounts-service is ready" 200 '"UP"' "$accounts/actuator/health/readiness"
expect "transfer-service is ready" 200 '"UP"' "$transfers/actuator/health/readiness"
expect "foreign account is not found" 404 '"NOT_FOUND"' \
  -H "X-Customer-Id: ana" "$accounts/api/v1/accounts/100002"
expect "customer is required" 400 '"INVALID_REQUEST"' "$accounts/api/v1/accounts"

ana_before=$(balance ana 100001)
bruno_before=$(balance bruno 100002)

submit "transfer is accepted" 202 "$key" 1
id=$(field id)
wait_for "$id" COMPLETED

submit "repeated request returns the same transfer" 200 "$key" 1
[[ $(field id) == "$id" ]]

submit "transfer above the balance is accepted" 202 "$key-large" 999999999
wait_for "$(field id)" DECLINED

submit "transfer above the risk limit is accepted" 202 "$key-risk" 500001 diego 100004
wait_for "$(field id)" DECLINED diego
[[ "$response" == *AMOUNT_LIMIT_EXCEEDED* ]]

ana_after=$(balance ana 100001)
bruno_after=$(balance bruno 100002)
if ((ana_after != ana_before - 1 || bruno_after != bruno_before + 1)); then
  printf 'FAIL  balances: ana %s -> %s, bruno %s -> %s\n' \
    "$ana_before" "$ana_after" "$bruno_before" "$bruno_after"
  exit 1
fi
printf 'ok    money moved once\n'
