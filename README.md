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
| 2 | Transfers through Kafka | Next |
| 3 | Risk analysis in Go, expiration and failed messages | Planned |
| 4 | Login and permissions with Keycloak | Planned |
| 5 | Tracing, auditor, failure and load tests | Planned |
| 6 | Angular console | Planned |
| 7 | Final documentation and demonstration | Planned |

Reservations are internal operations for now. Part 2 connects them to Kafka.

## Run

Requires Docker.

```powershell
Copy-Item .env.example .env
docker compose up -d --build --wait
```

Replace the example passwords in `.env` before the first start. Ports accept connections from this computer only.

Swagger UI: <http://127.0.0.1:8081/swagger-ui.html>

| Customer | Account | Opening balance |
|---|---|---|
| `ana` | 100001 | R$ 2,500.00 |
| `bruno` | 100002 | R$ 800.00 |
| `carla` | 100003 | R$ 0.00 |

Until login is added in part 4, the `X-Customer-Id` header identifies the customer. It is not a security control.

```powershell
curl.exe -i -H "X-Customer-Id: ana" http://127.0.0.1:8081/api/v1/accounts/100001
curl.exe -i -H "X-Customer-Id: ana" http://127.0.0.1:8081/api/v1/accounts/100001/entries
curl.exe -i -H "X-Customer-Id: ana" http://127.0.0.1:8081/api/v1/accounts/100002
```

The first two return 200. The last one returns 404, because the account belongs to someone else. Amounts are in cents.

Stop with `docker compose down`. Adding `-v` also deletes the data.

## Test

Requires JDK 25 and Docker.

```powershell
.\mvnw.cmd verify
```

The tests use a real PostgreSQL started by Testcontainers. `.\mvnw.cmd spotless:apply` fixes formatting. With the stack running, `bash scripts/smoke-test.sh` checks it through HTTP.

## How the money stays safe

- **Double entry.** Every posting debits one account and credits another by the same amount. Opening balances come from an internal funding account, so the whole ledger always adds up to zero.
- **Reservation first.** Money is set aside before it moves. Available = balance − reserved, and a database constraint prevents a negative result.
- **Safe repetition.** Reserving, settling or releasing the same transfer again returns the first result.
- **Fixed lock order.** Accounts are always locked in the same order, so opposite transfers do not block each other.
- **Append-only ledger.** The service connects with a database user that cannot change or delete ledger entries. A separate user runs migrations.
- **Whole cents.** Amounts are 64-bit integers, never floating point.
