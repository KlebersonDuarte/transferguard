#!/usr/bin/env bash
set -euo pipefail

export MSYS_NO_PATHCONV=1
folder=$(mktemp -d)
trap 'rm -rf "$folder"' EXIT
mounted=$(cygpath -m "$folder" 2>/dev/null || echo "$folder")

for service in accounts-service transfer-service risk-service auditor console; do
  echo "Scanning $service"
  docker save "transferguard-$service" -o "$mounted/$service.tar"
  docker run --rm -v "$mounted:/images:ro" ghcr.io/google/osv-scanner:v2.8.1 \
    scan image --archive "/images/$service.tar"
done
