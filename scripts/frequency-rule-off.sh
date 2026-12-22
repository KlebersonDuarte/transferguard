restore_frequency_rule() {
  unset RISK_FREQUENCY_LIMIT
  docker compose up -d --no-deps --wait risk-service > /dev/null 2>&1
}

trap restore_frequency_rule EXIT
export RISK_FREQUENCY_LIMIT=0
docker compose up -d --no-deps --wait risk-service > /dev/null 2>&1
