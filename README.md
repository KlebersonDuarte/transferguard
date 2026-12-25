# TransferGuard

[![CI](https://github.com/KlebersonDuarte/transferguard/actions/workflows/ci.yml/badge.svg)](https://github.com/KlebersonDuarte/transferguard/actions/workflows/ci.yml)

Simulated bank transfers that keep money consistent when services fail.

A transfer passes through several services, and any of them can stop halfway. TransferGuard reserves the money, analyzes the risk and then settles or releases the reservation, so money never disappears, is duplicated or stays locked.

All accounts, people and money are fictitious. The project runs locally.

![A transfer on hold while the risk service is stopped](docs/images/transfer-on-hold.png)

Built with Java 25, Spring Boot, Go, Kafka, PostgreSQL, Keycloak, Angular, OpenTelemetry and Docker Compose.

## Results

Measured on one development computer.

| Test | Result |
|---|---|
| 1,000 transfers while five components were killed one by one | Every transfer finished, and no money was lost, duplicated or stuck |
| 100 reservations at the same time with money for 10 | Exactly 10 accepted |
| 50 requests per second for one minute | 95% accepted within 15 ms |
| Risk service stopped | The money returned after 30 seconds |
| Data changed by hand in four ways | The auditor noticed all four |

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
| `console` | Web pages for customers and the operator, in Angular |
| `contracts` | Protobuf messages |
| `common` | Outbox, inbox, access control and error handling shared by the services |
| `test-support` | PostgreSQL, Kafka and access tokens for the tests |
| `tools` | Auditor, in Go, and the k6 load scripts |
| `infra` | Databases, the Keycloak users, roles, clients and sign-in page, and the Grafana dashboard |

## Run

Requires Docker.

```powershell
Copy-Item .env.example .env
docker compose up -d --build --wait
```

Replace the example passwords in `.env` before the first start. Ports accept connections from this computer only.

Keycloak holds the demo users. All of them use the `DEMO_PASSWORD` value from `.env`.

| Customer | Account | Opening balance |
|---|---|---|
| `ana` | 100001 | R$ 2,500.00 |
| `bruno` | 100002 | R$ 800.00 |
| `carla` | 100003 | R$ 0.00 |
| `diego` | 100004 | R$ 20,000.00 |

`olivia` is the operator. She has no account and sees only the operations.

Open http://127.0.0.1:4200 and sign in as Ana. Send money to account 100002 and watch each step on the page. Yellow marks money that is still on its way. Olivia sees transfers that need attention and failed messages, which she can replay.

## Use the API

Sign in as Ana. The token is valid for 15 minutes.

```powershell
function Get-Token($user) {
    $password = (Select-String '^DEMO_PASSWORD=(.*)' .env).Matches.Groups[1].Value
    (curl.exe -s http://127.0.0.1:8180/realms/transferguard/protocol/openid-connect/token -d grant_type=password -d client_id=transferguard-cli -d username=$user --data-urlencode "password=$password" | ConvertFrom-Json).access_token
}
$ana = Get-Token ana
```

Send R$ 150.00 from Ana to Bruno. Amounts are in cents.

```powershell
'{"sourceAccountNumber":"100001","destinationAccountNumber":"100002","amountCents":15000}' | curl.exe -i http://127.0.0.1:8082/api/v1/transfers -H "Authorization: Bearer $ana" -H "Idempotency-Key: first-transfer" -H "Content-Type: application/json" --data-binary "@-"
curl.exe -H "Authorization: Bearer $ana" http://127.0.0.1:8082/api/v1/transfers
curl.exe -H "Authorization: Bearer $ana" http://127.0.0.1:8081/api/v1/accounts/100001
```

The request returns 202 while the transfer is still running. The list shows it as `COMPLETED` about a second later. Repeating the first command returns 200 with the same transfer, and the money moves only once.

Diego has enough money for R$ 6,000.00, but the risk rules decline it:

```powershell
$diego = Get-Token diego
'{"sourceAccountNumber":"100004","destinationAccountNumber":"100002","amountCents":600000}' | curl.exe -i http://127.0.0.1:8082/api/v1/transfers -H "Authorization: Bearer $diego" -H "Idempotency-Key: risky-transfer" -H "Content-Type: application/json" --data-binary "@-"
curl.exe -H "Authorization: Bearer $diego" http://127.0.0.1:8082/api/v1/transfers
```

The operator reviews transfers that keep retrying and messages that could not be processed. Sending a message again returns 202 the first time and 409 after that.

```powershell
$olivia = Get-Token olivia
curl.exe -H "Authorization: Bearer $olivia" http://127.0.0.1:8082/api/v1/operations/transfers
curl.exe -H "Authorization: Bearer $olivia" "http://127.0.0.1:8082/api/v1/operations/dead-letters?status=OPEN"
curl.exe -X POST -H "Authorization: Bearer $olivia" http://127.0.0.1:8082/api/v1/operations/dead-letters/<id>/replay
```

| Answer | Meaning |
|---|---|
| 401 | No token, or it is expired, forged or issued for another application |
| 403 | The role does not allow the endpoint |
| 404 | The account or transfer does not exist or belongs to someone else |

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

Keycloak starts from `infra/keycloak/transferguard-realm.json` and keeps nothing else, so changes made in its screens are lost when the container is recreated.

When a new version changes that file or the sign-in page in `infra/keycloak-theme`, load it with `docker compose up -d --wait --force-recreate --no-deps keycloak`.

When a new version adds a database or a database user, add its passwords from `.env.example` to `.env` and run:

```powershell
docker compose up -d --wait postgres
docker compose exec postgres sh /docker-entrypoint-initdb.d/create-databases.sh
```

## Follow a transfer

Grafana is optional and needs about 1.3 GB of memory. Uncomment `COMPOSE_PATH_SEPARATOR` and `COMPOSE_FILE` in `.env`, then run `docker compose up -d --wait` again.

Open http://127.0.0.1:3000. The dashboard shows finished transfers, waiting times and messages that need attention. Each row of **Recent transfers** opens the path of one transfer through both Java services, Kafka and the Go service. To find a transfer by its ID, search Tempo for `{ span.transfer.id = "<id>" }`.

![Dashboard during a load test](docs/images/dashboard.png)

The trace continues after a restart, because its context is stored with each message in the outbox. Log lines carry the same trace ID.

To remove Grafana, comment the two lines again and run `docker compose up -d --remove-orphans`.

## Check the money

```powershell
docker compose run --rm auditor
```

The auditor is a separate program that shares no code with the services. Its database user can only read the columns it compares. It waits for unfinished transfers and then checks that:

- every posting and the whole ledger add up to zero
- each balance equals the sum of its entries
- each reserved amount equals the active reservations
- every transfer has a final outcome
- completed transfers moved the exact amount once, between the right accounts
- declined and expired transfers moved nothing
- all money movements belong to a known transfer

It exits with 0 when everything matches, 1 when it finds a difference and 2 when it could not check. Use `-live` to check only the ledger while transfers are running.

## Test

Requires JDK 25 and Docker.

```powershell
.\mvnw.cmd verify
```

The tests use a real PostgreSQL and Kafka started by Testcontainers. `.\mvnw.cmd spotless:apply` fixes formatting. The Go tests run in containers, so Go does not need to be installed:

```powershell
docker compose -f risk-service/compose.test.yaml run --rm tests
docker run --rm -v "${PWD}/tools/auditor:/src" -w /src golang:1.27.5 go test ./...
```

The console tests need Node.js 24. The browser tests use the installed Chrome and the running stack:

```powershell
Set-Location console
npm ci
npm test
npm run test:browser
```

The scripts below need Bash. On Windows, run them in Git Bash, because `bash` in PowerShell opens WSL.

With the stack running, `bash scripts/smoke-test.sh` checks it through HTTP and `bash scripts/risk-outage-test.sh` stops `risk-service` to confirm that the money returns. The smoke test makes one risk-assessed transfer per run, so the frequency rule declines it after five runs in 10 minutes. Set `RISK_FREQUENCY_LIMIT=0` to disable the rule.

| Script | What it proves |
|---|---|
| `bash scripts/auditor-test.sh` | The auditor notices data changed by hand. The data is restored afterwards |
| `bash scripts/load-test.sh 50 60s` | 95% of the requests are accepted within 300 ms at 50 per second |
| `bash scripts/chaos-test.sh 1000` | 1,000 transfers survive while the three services, Kafka and PostgreSQL are killed one by one |

These scripts move money between the demo accounts. The load and chaos tests turn the frequency rule off while they run, because they exceed it on purpose, and end with a full audit.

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

## Limits

- Kafka and PostgreSQL run as single instances, so a transfer waits while one of them is down.
- Everything runs over HTTP on one computer. A real deployment needs TLS and managed secrets.
- An access token stays valid for up to 5 minutes after signing out of the console.

## License

The code is available under the [Apache License 2.0](LICENSE). You may use, change and share it, as long as you keep the license and the [credit to the author](NOTICE). The fonts in the console and in the sign-in theme, Besley and Libre Franklin, keep the SIL Open Font License. Its text is next to the [theme fonts](infra/keycloak-theme/login/resources/fonts/).
