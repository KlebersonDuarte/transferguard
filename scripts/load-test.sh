#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
export MSYS_NO_PATHCONV=1
source scripts/frequency-rule-off.sh

result=0
docker compose run --rm -T -e "RATE=${1:-50}" -e "DURATION=${2:-60s}" load run --quiet /scripts/load.js || result=$?
docker compose run --rm -T auditor
exit "$result"
