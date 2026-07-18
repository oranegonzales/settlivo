# Settlivo

[![CI](https://github.com/oranegonzales/settlivo/actions/workflows/ci.yml/badge.svg)](https://github.com/oranegonzales/settlivo/actions/workflows/ci.yml)
[![CodeQL](https://github.com/oranegonzales/settlivo/actions/workflows/codeql.yml/badge.svg)](https://github.com/oranegonzales/settlivo/actions/workflows/codeql.yml)

Settlivo is an event-driven payout reliability sandbox built with Java 21, Spring Boot,
PostgreSQL, and Kafka. It demonstrates the correctness problems that matter in financial
systems: concurrent retries, atomic state changes, durable event publication, bounded
failure recovery, and production-oriented observability.

This is a portfolio sandbox. It only accepts synthetic `demo_` destination tokens and
never moves real money or stores bank, card, or identity data.

## What this project proves

- Race-safe `Idempotency-Key` handling backed by PostgreSQL transaction advisory locks
- One ACID commit for the payout, request fingerprint, and event outbox record
- Lease-based outbox claiming with `FOR UPDATE SKIP LOCKED` for multi-instance workers
- At-least-once Kafka publication with idempotent producer settings and bounded retries
- Versioned event envelopes and an explicit consumer-idempotency contract
- Flyway-owned schema, database constraints, query indexes, and HikariCP configuration
- RFC 9457 problem responses, correlation IDs, security headers, and bounded demo writes
- Actuator health probes and Prometheus metrics
- Testcontainers integration coverage, including a simultaneous-request race test
- Reproducible Gradle, Docker, GitHub Actions, CodeQL, and Dependabot workflows
- A same-origin browser demo with no API key field in public-sandbox mode

## System design

```mermaid
flowchart TD
    Client["Browser or API client"] --> API["Payout API"]
    API --> Transaction["PostgreSQL transaction"]
    Transaction --> Payout[("Payout + idempotency")]
    Transaction --> Outbox[("Outbox event")]
    Outbox --> Publisher["Leased outbox publisher"]
    Publisher --> Kafka["Kafka topic"]
    Kafka --> Consumer["Idempotent downstream consumer"]
```

The API does **not** publish to Kafka inside the request transaction. A successful commit
means both the payout and its unpublished event are durable. A worker later claims events
with an expiring lease, publishes them, and records completion. A crash after Kafka accepts
an event but before PostgreSQL records completion can create a duplicate, so downstream
consumers must deduplicate by `eventId`.

More detail is in [Architecture](docs/architecture.md),
[ADR 001](docs/adr/001-modular-monolith.md), and
[ADR 002](docs/adr/002-transactional-outbox.md).

## Run locally on Windows

### Prerequisites

- Git
- JDK 21 (Android Studio's bundled JDK is also acceptable if it is version 21)
- Docker Desktop with Linux containers enabled

Open PowerShell and run:

```powershell
git clone https://github.com/oranegonzales/settlivo.git
cd settlivo
docker compose up -d
docker compose ps
.\gradlew.bat clean test
.\gradlew.bat bootRun
```

Open [http://localhost:8080](http://localhost:8080). The defaults in `application.yml`
match the local containers, so no secret or API key configuration is required.

If PowerShell cannot find Java, point it at Android Studio's bundled runtime for the
current terminal:

```powershell
$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"
$env:Path = "$env:JAVA_HOME\bin;$env:Path"
java -version
.\gradlew.bat clean test
```

### Exercise idempotency from PowerShell

Keep the app running, open a second PowerShell window, and run:

```powershell
$AccountId = [guid]::NewGuid().ToString()
$Key = [guid]::NewGuid().ToString()
$Body = @{
  accountId = $AccountId
  amount = 125.50
  currency = "JMD"
  destinationToken = "demo_mobile_wallet"
} | ConvertTo-Json

$Headers = @{ "Idempotency-Key" = $Key }
$First = Invoke-WebRequest `
  -Method Post `
  -Uri "http://localhost:8080/api/v1/payouts" `
  -Headers $Headers `
  -ContentType "application/json" `
  -Body $Body
$First.Content

$Replay = Invoke-WebRequest `
  -Method Post `
  -Uri "http://localhost:8080/api/v1/payouts" `
  -Headers $Headers `
  -ContentType "application/json" `
  -Body $Body
$Replay.Content
```

The first response is `201 Created`. The replay is `200 OK`, has the same payout ID, and
sets `idempotencyReplayed` to `true`. Only one payout and one outbox event exist.

### Inspect Kafka delivery

Create a payout, then run:

```powershell
docker compose exec kafka /opt/kafka/bin/kafka-console-consumer.sh `
  --bootstrap-server localhost:9092 `
  --topic settlivo.payout.lifecycle.v1 `
  --from-beginning
```

Stop local infrastructure without deleting data:

```powershell
docker compose stop
```

To delete only this project's local container volumes:

```powershell
docker compose down --volumes
```

## Configuration

| Variable | Default | Purpose |
|---|---:|---|
| `DATABASE_URL` | `jdbc:postgresql://localhost:5432/settlivo` | JDBC PostgreSQL URL |
| `DATABASE_USERNAME` | `settlivo` | Database role |
| `DATABASE_PASSWORD` | local-only value | Database password; always override online |
| `DATABASE_POOL_MAX_SIZE` | `10` | Maximum Hikari connections |
| `KAFKA_BOOTSTRAP_SERVERS` | `localhost:9092` | Comma-separated Kafka brokers |
| `SETTLIVO_MESSAGING_PUBLISHER_ENABLED` | `true` | Enables outbox-to-Kafka worker |
| `SETTLIVO_MESSAGING_TOPIC` | `settlivo.payout.lifecycle.v1` | Versioned lifecycle topic |
| `SETTLIVO_SECURITY_AUTH_MODE` | `PUBLIC_DEMO` | `PUBLIC_DEMO` or `API_KEY` |
| `SETTLIVO_API_KEY` | empty | Required and at least 32 characters only in `API_KEY` mode |
| `SETTLIVO_WRITE_LIMIT_PER_MINUTE` | `30` | Per-instance, per-client demo write ceiling |
| `PORT` | `8080` | HTTP port assigned by the host |

`PUBLIC_DEMO` is intentionally anonymous but restricted to synthetic tokens, capped
amounts, and rate-limited writes. `API_KEY` mode is available for a private deployment.
For a horizontally scaled production system, enforce rate limits and identity at an API
gateway rather than relying on the in-process demo limiter.

## Free-host deployment

The web service can run on Render with a Neon PostgreSQL database. A free hosted Kafka
dependency is deliberately not required: set `SETTLIVO_MESSAGING_PUBLISHER_ENABLED=false`
for the public demo, while the same Docker Compose stack and code path run Kafka locally.
Unpublished events remain durable in the outbox and can be published when a broker is
configured.

Use a separate Neon database for Settlivo. In Render, configure:

```text
DATABASE_URL=jdbc:postgresql://<neon-host>/<database>?sslmode=require
DATABASE_USERNAME=<neon-role>
DATABASE_PASSWORD=<neon-password>
SETTLIVO_MESSAGING_PUBLISHER_ENABLED=false
SETTLIVO_SECURITY_AUTH_MODE=PUBLIC_DEMO
```

Never commit these values. See [Deployment](docs/deployment.md) for the exact host setup
and the pooled-versus-direct Neon connection guidance.

## Verification

```powershell
.\gradlew.bat clean test jacocoTestReport bootJar
```

The integration suite requires Docker because it boots a real PostgreSQL container. The
HTML coverage report is written to `build/reports/jacoco/test/html/index.html`.

## Repository map

```text
src/main/java/.../api            HTTP contracts and problem responses
src/main/java/.../domain         transactional payout use case
src/main/java/.../idempotency    request fingerprints and PostgreSQL key locks
src/main/java/.../outbox         event envelope, leasing, and Kafka publisher
src/main/java/.../persistence    payout persistence model
src/main/java/.../security       public-demo guard and optional API-key mode
src/main/resources/db/migration  Flyway-owned PostgreSQL schema
src/main/resources/static        zero-secret browser demo
docs                             architecture, operations, security, and ADRs
```

## License

[Apache License 2.0](LICENSE)
