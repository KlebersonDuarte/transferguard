#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."

docker build --quiet --output risk-service/internal/contracts contracts
