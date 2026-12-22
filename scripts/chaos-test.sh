#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
export MSYS_NO_PATHCONV=1
source scripts/frequency-rule-off.sh

transfers=${1:-1000}
components=(risk-service accounts-service kafka transfer-service postgres)

docker compose run --rm -T -e "TRANSFERS=$transfers" load run --quiet /scripts/chaos.js \
  2> >(grep -v 'Request Failed' >&2) &
load=$!
sleep 10

for component in "${components[@]}"; do
  if ! kill -0 "$load" 2> /dev/null; then
    printf 'FAIL  the transfers ended before %s was stopped\n' "$component"
    exit 1
  fi
  docker compose kill -s SIGKILL "$component" > /dev/null 2>&1
  printf 'down  %s\n' "$component"
  sleep 5
  docker compose up -d --no-deps --no-recreate --wait "$component" > /dev/null 2>&1
  printf 'up    %s\n' "$component"
  sleep 5
done

wait "$load"
docker compose run --rm -T auditor
