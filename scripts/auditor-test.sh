#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
export MSYS_NO_PATHCONV=1

sql() {
  docker compose exec -T postgres psql -v ON_ERROR_STOP=1 -qAtX -U postgres -d "$1" -c "$2"
}

audit() {
  docker compose run --rm -T auditor 2> /dev/null
}

undo=()
restore() {
  if ((${#undo[@]})); then
    sql "${undo[@]}"
    undo=()
  fi
}
trap restore EXIT

expect_detection() {
  local description=$1 text=$2 output result=0
  output=$(audit) || result=$?
  restore
  if ((result != 1)) || [[ "$output" != *"$text"* ]]; then
    printf 'FAIL  %s was not detected:\n%s\n' "$description" "$output"
    exit 1
  fi
  printf 'ok    %s is detected\n' "$description"
}

audit

undo=(accounts_db "UPDATE accounts SET balance_cents = balance_cents - 1 WHERE number = '100001'")
sql accounts_db "UPDATE accounts SET balance_cents = balance_cents + 1 WHERE number = '100001'"
expect_detection "one cent added to a balance" "account 100001 has"

id=$(sql transfers_db "SELECT id FROM transfers WHERE status = 'COMPLETED' ORDER BY requested_at DESC LIMIT 1")
undo=(transfers_db "UPDATE transfers SET amount_cents = amount_cents - 1 WHERE id = '$id'")
sql transfers_db "UPDATE transfers SET amount_cents = amount_cents + 1 WHERE id = '$id'"
expect_detection "a different amount in the ledger" "$id should move"

undo=(transfers_db "UPDATE transfers SET status = 'COMPLETED' WHERE id = '$id'")
sql transfers_db "UPDATE transfers SET status = 'DECLINED' WHERE id = '$id'"
expect_detection "money moved by a declined transfer" "$id is DECLINED"

undo=(accounts_db "UPDATE holds SET status = 'SETTLED' WHERE transfer_id = '$id'")
sql accounts_db "UPDATE holds SET status = 'ACTIVE' WHERE transfer_id = '$id'"
expect_detection "a reservation left active" "its reservation is \"ACTIVE\""

audit > /dev/null
printf 'ok    data restored\n'
