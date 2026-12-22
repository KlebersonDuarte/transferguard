# TransferGuard

[![CI](https://github.com/KlebersonDuarte/transferguard/actions/workflows/ci.yml/badge.svg)](https://github.com/KlebersonDuarte/transferguard/actions/workflows/ci.yml)

Simulated bank transfers that keep money consistent when services fail.

A transfer passes through several services, and any of them can stop halfway. TransferGuard reserves the money, analyzes the risk and then settles or releases the reservation, so money never disappears, is duplicated or stays locked.

All accounts, people and money are fictitious. The project runs locally.

## Status

The project is built in parts. Each part is tested before the next one starts.

| Part | Content | Status |
|---|---|---|
| 1 | Accounts, ledger, reservations, balance and statement | Done |
| 2 | Transfers through Kafka | Done |
| 3 | Risk analysis in Go, expiration and failed messages | Done |
| 4 | Login and permissions with Keycloak | Planned |
| 5 | Tracing, auditor, failure and load tests | Planned |
| 6 | Angular console | Planned |
| 7 | Final documentation and demonstration | Planned |

## How a transfer works

```mermaid
sequenceDiagram
    actor C as Customer
    participant T as transfer-service
    participant K as Kafka
    participant A as accounts-service
    participant R as risk-service
    C->>T: POST /transfers
    T-->>C: 202 Accepted
    T->>K: ReserveFunds
    K->>A: ReserveFunds
    A->>K: FundsReserved
    K->>T: FundsReserved
    T->>K: AssessTransfer
    K->>R: AssessTransfer
    R->>K: RiskApproved
    K->>T: RiskApproved
    T->>K: SettleFunds
    K->>A: SettleFunds
    A->>K: FundsSettled
    K->>T: FundsSettled
    Note over T: COMPLETED
```

A declined transfer releases the money instead of settling it. So does a transfer that waits more than 30 seconds for an answer, which ends as `EXPIRED`.

| Risk rule | Declines | Reason code |
|---|---|---|
| Amount | Above R$ 5,000.00 | `AMOUNT_LIMIT_EXCEEDED` |
| Night | Above R$ 1,000.00 from 20:00 to 06:00, São Paulo time | `NIGHT_LIMIT_EXCEEDED` |
| Frequency | The sixth transfer of an account within 10 minutes | `FREQUENCY_LIMIT_EXCEEDED` |

| Folder | Content |
|---|---|
| `transfer-service` | Receives requests and coordinates each step |
| `accounts-service` | Accounts, ledger and reservations |
| `risk-service` | Risk rules, in Go |
| `contracts` | Protobuf messages |
| `common` | Outbox, inbox and error handling shared by the services |
| `test-support` | PostgreSQL and Kafka for the tests |

## Run

Requires Docker.

```powershell
Copy-Item .env.example .env
docker compose up -d --build --wait
```

Replace the example passwords in `.env` before the first start. Ports accept connections from this computer only.

| Customer | Account | Opening balance |
|---|---|---|
| `ana` | 100001 | R$ 2,500.00 |
| `bruno` | 100002 | R$ 800.00 |
| `carla` | 100003 | R$ 0.00 |
| `diego` | 100004 | R$ 20,000.00 |

Until login is added in part 4, the `X-Customer-Id` header identifies the customer. It is not a security control.

Send R$ 150.00 from Ana to Bruno. Amounts are in cents.

```powershell
'{"sourceAccountNumber":"100001","destinationAccountNumber":"100002","amountCents":15000}' | curl.exe -i http://127.0.0.1:8082/api/v1/transfers -H "X-Customer-Id: ana" -H "Idempotency-Key: first-transfer" -H "Content-Type: application/json" --data-binary "@-"
curl.exe -H "X-Customer-Id: ana" http://127.0.0.1:8082/api/v1/transfers
curl.exe -H "X-Customer-Id: ana" http://127.0.0.1:8081/api/v1/accounts/100001
```

The request returns 202 while the transfer is still running. The list shows it as `COMPLETED` about a second later. Repeating the first command returns 200 with the same transfer, and the money moves only once.

Diego has enough money for R$ 6,000.00, but the risk rules decline it:

```powershell
'{"sourceAccountNumber":"100004","destinationAccountNumber":"100002","amountCents":600000}' | curl.exe -i http://127.0.0.1:8082/api/v1/transfers -H "X-Customer-Id: diego" -H "Idempotency-Key: risky-transfer" -H "Content-Type: application/json" --data-binary "@-"
curl.exe -H "X-Customer-Id: diego" http://127.0.0.1:8082/api/v1/transfers
```

The risk rules can be changed in `.env`:

| Variable | Default | Meaning |
|---|---|---|
| `RISK_AMOUNT_LIMIT_CENTS` | 500000 | Highest amount per transfer |
| `RISK_NIGHT_LIMIT_CENTS` | 100000 | Highest amount per transfer at night |
| `RISK_NIGHT_START_HOUR`, `RISK_NIGHT_END_HOUR` | 20, 6 | Night hours |
| `RISK_TIME_ZONE` | America/Sao_Paulo | Time zone of the night hours |
| `RISK_FREQUENCY_LIMIT` | 5 | Transfers per account in the window, 0 disables the rule |
| `RISK_FREQUENCY_WINDOW` | 10m | Length of the window |

Stop with `docker compose down`. Adding `-v` also deletes the data.

When a new version adds a database, add its passwords from `.env.example` to `.env` and run:

```powershell
docker compose up -d --wait postgres
docker compose exec postgres sh /docker-entrypoint-initdb.d/create-databases.sh
```

## Test

Requires JDK 25 and Docker.

```powershell
.\mvnw.cmd verify
```

The tests use a real PostgreSQL and Kafka started by Testcontainers. `.\mvnw.cmd spotless:apply` fixes formatting. The Go tests run in containers, so Go does not need to be installed:

```powershell
docker compose -f risk-service/compose.test.yaml run --rm tests
```

With the stack running, `bash scripts/smoke-test.sh` checks it through HTTP and `bash scripts/risk-outage-test.sh` stops `risk-service` to confirm that the money returns. The smoke test makes one risk-assessed transfer per run, so the frequency rule declines it after five runs in 10 minutes. Set `RISK_FREQUENCY_LIMIT=0` to disable the rule.

`bash scripts/scan-images.sh` checks the built images for known vulnerabilities.

After changing a message in `contracts`, run `bash scripts/generate-go-contracts.sh`.

## How the money stays safe

- **Double entry.** Every posting debits one account and credits another by the same amount. Opening balances come from an internal funding account, so the whole ledger always adds up to zero.
- **No lost messages.** A message is saved in the same transaction as the change that caused it, then published to Kafka.
- **No repeated effects.** Each service remembers the messages it has processed.
- **No stuck money.** Waiting steps have a deadline. Settlements and releases are repeated until they are confirmed.
- **No blocked queue.** An unreadable message is stored for review and the next ones continue.
- **Reservation first.** Money is set aside before it moves. Available = balance − reserved, and a database constraint prevents a negative result.
- **Safe repetition.** Reserving, settling or releasing the same transfer again returns the first result.
- **Fixed lock order.** Accounts are always locked in the same order, so opposite transfers do not block each other.
- **Append-only ledger.** The service connects with a database user that cannot change or delete ledger entries. A separate user runs migrations.
- **Whole cents.** Amounts are 64-bit integers, never floating point.
