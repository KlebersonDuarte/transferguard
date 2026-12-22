#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
export MSYS_NO_PATHCONV=1

accounts="http://127.0.0.1:8081"
transfers="http://127.0.0.1:8082"
key="smoke-$(date +%s)-$RANDOM"

declare -A tokens
for user in ana bruno diego olivia; do
  tokens[$user]=$(bash scripts/login.sh "$user")
done
foreign_token=$(bash scripts/login.sh ana admin-cli)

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
  response=$(curl -sS -H "Authorization: Bearer ${tokens[$1]}" "$accounts/api/v1/accounts/$2")
  field availableCents
}

submit() {
  local customer=${5:-ana} source=${6:-100001}
  expect "$1" "$2" '"id"' -X POST "$transfers/api/v1/transfers" \
    -H "Authorization: Bearer ${tokens[$customer]}" -H "Idempotency-Key: $3" \
    -H "Content-Type: application/json" \
    -d "{\"sourceAccountNumber\":\"$source\",\"destinationAccountNumber\":\"100002\",\"amountCents\":$4}"
}

wait_for() {
  local id=$1 status=$2 customer=${3:-ana}
  for _ in {1..60}; do
    response=$(curl -sS -H "Authorization: Bearer ${tokens[$customer]}" "$transfers/api/v1/transfers/$id")
    [[ $(field status) == "$status" ]] && printf 'ok    transfer is %s\n' "$status" && return
    sleep 0.5
  done
  printf 'FAIL  transfer did not reach %s:\n%s\n' "$status" "$response"
  exit 1
}

expect "accounts-service is ready" 200 '"UP"' "$accounts/actuator/health/readiness"
expect "transfer-service is ready" 200 '"UP"' "$transfers/actuator/health/readiness"
expect "foreign account is not found" 404 '"NOT_FOUND"' \
  -H "Authorization: Bearer ${tokens[ana]}" "$accounts/api/v1/accounts/100002"
expect "sign-in is required" 401 '"UNAUTHENTICATED"' "$accounts/api/v1/accounts"
expect "customer header is ignored" 401 '"UNAUTHENTICATED"' \
  -H "X-Customer-Id: ana" "$transfers/api/v1/transfers"
expect "token of another application is refused" 401 '"UNAUTHENTICATED"' \
  -H "Authorization: Bearer $foreign_token" "$accounts/api/v1/accounts"
expect "operator has no accounts" 403 '"FORBIDDEN"' \
  -H "Authorization: Bearer ${tokens[olivia]}" "$accounts/api/v1/accounts"
expect "customer cannot review failed messages" 403 '"FORBIDDEN"' \
  -H "Authorization: Bearer ${tokens[ana]}" "$transfers/api/v1/operations/dead-letters"
expect "operator reviews transfers that need attention" 200 '"totalElements"' \
  -H "Authorization: Bearer ${tokens[olivia]}" "$transfers/api/v1/operations/transfers"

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

printf '%s|garbage\n' "$key" | docker compose exec -T kafka \
  /opt/kafka/bin/kafka-console-producer.sh --bootstrap-server kafka:9092 --topic risk.events \
  --reader-property parse.key=true --reader-property key.separator='|'
operator="Authorization: Bearer ${tokens[olivia]}"
for _ in {1..40}; do
  letters=$(curl -sS -H "$operator" "$transfers/api/v1/operations/dead-letters?status=OPEN&size=100")
  response=$(grep -oE "\{[^{}]*\"key\":\"$key\"" <<<"$letters") && break
  sleep 0.5
done
letter=$(field id)
if [[ -z "$letter" ]]; then
  printf 'FAIL  the failed message was not stored\n'
  exit 1
fi
printf 'ok    failed message is stored\n'
expect "operator sends a failed message again" 202 '"replayedBy":"olivia"' \
  -X POST -H "$operator" "$transfers/api/v1/operations/dead-letters/$letter/replay"
expect "a message is sent again only once" 409 '"ALREADY_REPLAYED"' \
  -X POST -H "$operator" "$transfers/api/v1/operations/dead-letters/$letter/replay"
