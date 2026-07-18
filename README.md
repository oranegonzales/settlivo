# Settlivo

[![CI](https://github.com/oranegonzales/settlivo/actions/workflows/ci.yml/badge.svg)](https://github.com/oranegonzales/settlivo/actions/workflows/ci.yml)
[![CodeQL](https://github.com/oranegonzales/settlivo/actions/workflows/codeql.yml/badge.svg)](https://github.com/oranegonzales/settlivo/actions/workflows/codeql.yml)

Settlivo is an event-sourced payout saga orchestration sandbox. It coordinates synthetic
fund reservation, provider submission, settlement polling, compensation, and manual
recovery across PostgreSQL and Kafka.

Settlivo never moves real money. It rejects destination values that do not start with
`demo_` and accepts only provider names beginning with `sandbox-`.

## Why this is different from a ledger

A ledger records monetary entries and balances. Settlivo coordinates a long-running
workflow across unreliable external providers. Its central problem is deciding what to do
next when a distributed step succeeds, fails, arrives twice, or never settles.

Settlivo demonstrates:

- Event-sourced saga state reconstructed from an immutable PostgreSQL stream
- CQRS with a separate `payout_saga_views` query projection
- Reserve, submit, await settlement, settle, and compensate stages
- Kafka command, provider-event, and lifecycle topics
- Transactional command dispatch with delayed settlement checks
- Idempotent API creation without PostgreSQL advisory locks
- Duplicate provider-event handling through a processed-message inbox
- Provider-specific circuit breakers with closed, open, and half-open states
- Simulated outages, delays, duplicate events, and business failures
- Compensation that releases reserved funds after submission or settlement failure
- Dead-letter capture and operator-approved replay
- Testcontainers integration tests and a k6 load scenario
- A browser dashboard for saga timelines, chaos controls, and dead-letter replay

## Architecture

```mermaid
flowchart TD
    API["Saga API"] --> Store[("Event stream")]
    Store --> View[("CQRS view")]
    Store --> Outbox["Command outbox"]
    Outbox --> Commands["Kafka commands"]
    Commands --> Provider["Simulated provider"]
    Provider --> Events["Kafka provider events"]
    Events --> Orchestrator["Saga orchestrator"]
    Orchestrator --> Store
    Orchestrator --> DLQ["Dead letters"]
```

The event stream is the source of truth. Every accepted provider event advances the stream
with an expected version. The read projection is rebuilt conceptually from those facts and
exists only to make queries fast.

## Fastest Windows setup

This option runs the application, PostgreSQL, and Kafka entirely in Docker. You do not
need to install Java.

### 1. Install prerequisites

Install:

- Git for Windows
- Docker Desktop

Open Docker Desktop and wait until it says the engine is running. Docker Desktop must use
Linux containers.

### 2. Download Settlivo

Open PowerShell:

```powershell
git clone https://github.com/oranegonzales/settlivo.git
cd settlivo
```

If you are testing the draft pull-request branch before it is merged:

```powershell
git switch agent/bootstrap-settlivo
```

### 3. Start the complete system

```powershell
docker compose --profile full up --build
```

The first build downloads Java and Gradle dependencies. Wait until the application log
shows that Settlivo started on port 8080.

Open:

- Dashboard: [http://localhost:8080](http://localhost:8080)
- API index: [http://localhost:8080/api](http://localhost:8080/api)
- Health: [http://localhost:8080/actuator/health](http://localhost:8080/actuator/health)
- Prometheus metrics: [http://localhost:8080/actuator/prometheus](http://localhost:8080/actuator/prometheus)

### 4. Confirm every container is healthy

Open a second PowerShell window in the repository:

```powershell
docker compose --profile full ps
```

You should see `postgres`, `kafka`, and `app`. PostgreSQL and Kafka should report healthy.

### 5. Stop Settlivo

Press `Ctrl+C` in the window running Docker Compose, then run:

```powershell
docker compose --profile full down
```

To remove only Settlivo's local PostgreSQL data:

```powershell
docker compose --profile full down --volumes
```

## Development setup with Java 21

Use this option when editing Java code in IntelliJ IDEA or another editor.

### 1. Install development prerequisites

Install:

- Git for Windows
- JDK 21
- Docker Desktop
- IntelliJ IDEA Community Edition or Ultimate

Verify Java:

```powershell
java -version
```

The output must show version 21.

If Java is not found, set it for the current PowerShell window:

```powershell
$env:JAVA_HOME = "C:\Program Files\Java\jdk-21"
$env:Path = "$env:JAVA_HOME\bin;$env:Path"
java -version
```

### 2. Start PostgreSQL and Kafka

```powershell
docker compose up -d postgres kafka
docker compose ps
```

### 3. Run all automated checks

```powershell
.\gradlew.bat clean test jacocoTestReport bootJar
```

The integration tests start a real PostgreSQL Testcontainer. Docker Desktop must remain
running.

Reports are written to:

- `build/reports/tests/test/index.html`
- `build/reports/jacoco/test/html/index.html`

### 4. Start the application

```powershell
.\gradlew.bat bootRun
```

Open [http://localhost:8080](http://localhost:8080).

### 5. Stop infrastructure

```powershell
docker compose stop
```

## Start a saga from PowerShell

Keep Settlivo running and open another PowerShell window:

```powershell
$Key = [guid]::NewGuid().ToString()
$Body = @{
  accountId = [guid]::NewGuid().ToString()
  amount = 125.50
  currency = "JMD"
  destinationToken = "demo_mobile_wallet"
  provider = "sandbox-bank"
} | ConvertTo-Json

$Response = Invoke-RestMethod `
  -Method Post `
  -Uri "http://localhost:8080/api/v1/sagas" `
  -Headers @{ "Idempotency-Key" = $Key } `
  -ContentType "application/json" `
  -Body $Body

$Response | ConvertTo-Json -Depth 8
```

Query the complete event timeline:

```powershell
$Saga = Invoke-RestMethod `
  -Uri "http://localhost:8080/api/v1/sagas/$($Response.id)"
$Saga | ConvertTo-Json -Depth 8
```

The normal path is:

1. `PAYOUT_REQUESTED`
2. `FUNDS_RESERVED`
3. `PAYOUT_SUBMITTED`
4. `SETTLEMENT_PENDING`
5. `PAYOUT_SETTLED`

## Prove idempotency

Send the identical body using the same `$Key`:

```powershell
$Replay = Invoke-RestMethod `
  -Method Post `
  -Uri "http://localhost:8080/api/v1/sagas" `
  -Headers @{ "Idempotency-Key" = $Key } `
  -ContentType "application/json" `
  -Body $Body

$Response.id
$Replay.id
$Replay.idempotencyReplayed
```

Both IDs match and `idempotencyReplayed` is `true`. A different body with the same key
returns HTTP 409.

## Run chaos scenarios

Chaos profiles belong to a synthetic provider. Reset the profile before moving to another
scenario.

### Simulate duplicate provider events

```powershell
$Chaos = @{
  mode = "DUPLICATE"
  delayMs = 0
  settlementPendingChecks = 1
} | ConvertTo-Json

Invoke-RestMethod `
  -Method Put `
  -Uri "http://localhost:8080/api/v1/chaos/providers/sandbox-bank" `
  -ContentType "application/json" `
  -Body $Chaos
```

Create a new saga. The provider publishes each result twice, but each lifecycle transition
appears once because the orchestrator stores processed message IDs.

### Simulate delayed settlement

```powershell
$Chaos = @{
  mode = "SLOW"
  delayMs = 1500
  settlementPendingChecks = 3
} | ConvertTo-Json

Invoke-RestMethod `
  -Method Put `
  -Uri "http://localhost:8080/api/v1/chaos/providers/sandbox-bank" `
  -ContentType "application/json" `
  -Body $Chaos
```

The saga remains `SETTLEMENT_PENDING` for three checks before settling.

### Trigger compensation

```powershell
$Chaos = @{
  mode = "FAIL_SETTLEMENT"
  delayMs = 0
  settlementPendingChecks = 0
} | ConvertTo-Json

Invoke-RestMethod `
  -Method Put `
  -Uri "http://localhost:8080/api/v1/chaos/providers/sandbox-bank" `
  -ContentType "application/json" `
  -Body $Chaos
```

Create a saga. It reaches `SETTLEMENT_FAILED`, appends `COMPENSATION_REQUESTED`, releases
the reserved funds, and finishes as `COMPENSATED`.

### Open the circuit breaker

```powershell
$Chaos = @{
  mode = "OUTAGE"
  delayMs = 0
  settlementPendingChecks = 0
} | ConvertTo-Json

Invoke-RestMethod `
  -Method Put `
  -Uri "http://localhost:8080/api/v1/chaos/providers/sandbox-bank" `
  -ContentType "application/json" `
  -Body $Chaos
```

Create three new sagas. After the configured failure threshold, the provider profile API
reports the circuit as `OPEN`. New calls fail fast until the open duration expires.

### Create and replay a dead letter

Set the provider mode to `FAIL_COMPENSATION`, then create a saga that reaches compensation.
The saga enters `MANUAL_REVIEW` and stores a replay command.

List dead letters:

```powershell
$DeadLetters = Invoke-RestMethod `
  -Uri "http://localhost:8080/api/v1/dead-letters"
$DeadLetters | ConvertTo-Json -Depth 8
```

Reset the provider, then replay the first open record:

```powershell
Invoke-RestMethod `
  -Method Delete `
  -Uri "http://localhost:8080/api/v1/chaos/providers/sandbox-bank"

$OpenLetter = $DeadLetters | Where-Object { $_.status -eq "OPEN" } | Select-Object -First 1

Invoke-RestMethod `
  -Method Post `
  -Uri "http://localhost:8080/api/v1/dead-letters/$($OpenLetter.id)/replay"
```

The release command returns to Kafka. A successful provider result moves the saga from
`MANUAL_REVIEW` to `COMPENSATED`.

### Reset a provider profile

```powershell
Invoke-RestMethod `
  -Method Delete `
  -Uri "http://localhost:8080/api/v1/chaos/providers/sandbox-bank"
```

## Inspect Kafka topics

List topics:

```powershell
docker compose exec kafka /opt/kafka/bin/kafka-topics.sh `
  --bootstrap-server kafka:29092 `
  --list
```

Read saga lifecycle events:

```powershell
docker compose exec kafka /opt/kafka/bin/kafka-console-consumer.sh `
  --bootstrap-server kafka:29092 `
  --topic settlivo.saga.lifecycle.v1 `
  --from-beginning
```

The three application topics are:

| Topic | Purpose |
|---|---|
| `settlivo.saga.commands.v1` | Commands sent to synthetic providers |
| `settlivo.provider.events.v1` | Provider results returned to the orchestrator |
| `settlivo.saga.lifecycle.v1` | Immutable lifecycle facts for observers |

## Run the k6 load test

Install k6, keep the complete system running, then execute:

```powershell
k6 run .\load\k6-saga.js
```

To target another URL:

```powershell
$env:BASE_URL = "https://your-settlivo-host.example"
k6 run .\load\k6-saga.js
```

The scenario ramps to 10 virtual users, creates sagas, polls their CQRS views, and records
end-to-end completion time.

## Configuration

| Variable | Default | Purpose |
|---|---:|---|
| `DATABASE_URL` | `jdbc:postgresql://localhost:5432/settlivo` | PostgreSQL JDBC URL |
| `DATABASE_USERNAME` | `settlivo` | Database role |
| `DATABASE_PASSWORD` | local-only value | Database password |
| `KAFKA_BOOTSTRAP_SERVERS` | `localhost:9092` | Kafka brokers |
| `SETTLIVO_MESSAGING_ENABLED` | `true` | Enables topics, publisher, and listeners |
| `SETTLIVO_COMMAND_TOPIC` | `settlivo.saga.commands.v1` | Saga command topic |
| `SETTLIVO_PROVIDER_EVENT_TOPIC` | `settlivo.provider.events.v1` | Provider event topic |
| `SETTLIVO_LIFECYCLE_TOPIC` | `settlivo.saga.lifecycle.v1` | Saga lifecycle topic |
| `SETTLIVO_SETTLEMENT_POLL_DELAY` | `2s` | Delay before the next settlement check |
| `SETTLIVO_MAX_SETTLEMENT_CHECKS` | `5` | Pending checks before compensation |
| `SETTLIVO_PROVIDER_FAILURE_THRESHOLD` | `3` | Failures that open a provider circuit |
| `SETTLIVO_PROVIDER_CIRCUIT_OPEN_DURATION` | `10s` | Circuit open duration |
| `SETTLIVO_SECURITY_AUTH_MODE` | `PUBLIC_DEMO` | `PUBLIC_DEMO` or `API_KEY` |
| `SETTLIVO_API_KEY` | empty | Required in `API_KEY` mode |
| `PORT` | `8080` | HTTP port |

## Repository map

```text
src/main/java/.../application   saga use cases and orchestration
src/main/java/.../domain        event-sourced aggregate and transitions
src/main/java/.../eventstore    PostgreSQL event stream
src/main/java/.../query         CQRS read projection
src/main/java/.../messaging     Kafka contracts, listeners, and outbox
src/main/java/.../provider      provider simulation and circuit breakers
src/main/java/.../deadletter    capture and replay
src/main/java/.../api           REST contracts and chaos controls
src/main/resources/static       browser operations dashboard
load                            k6 end-to-end load scenario
docs                            architecture, operations, deployment, and ADRs
```

## Production boundaries

Settlivo is a portfolio sandbox. A real payment platform would additionally require
authenticated principals, account authorization, a reviewed monetary ledger, fraud and
sanctions controls, provider credentials, encrypted sensitive fields, distributed rate
limits, durable circuit state, reconciliation, audit retention, backup drills, and formal
incident response.

## License

[Apache License 2.0](LICENSE)
