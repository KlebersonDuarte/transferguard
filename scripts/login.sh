#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."

password=$(sed -n 's/^DEMO_PASSWORD=//p' .env | tr -d '\r')
response=$(curl -sS --max-time 10 \
  "http://127.0.0.1:8180/realms/transferguard/protocol/openid-connect/token" \
  -d grant_type=password -d "client_id=${2:-transferguard-cli}" -d "username=$1" \
  --data-urlencode "password=$password")
token=$(sed -nE 's/.*"access_token":"([^"]+)".*/\1/p' <<<"$response")
if [[ -z "$token" ]]; then
  printf 'Sign-in failed for %s: %s\n' "$1" "$response" >&2
  exit 1
fi
printf '%s\n' "$token"
