# Deployment

## Public portfolio deployment

The lowest-cost useful deployment separates three concerns:

- Render runs the Dockerized Spring Boot web service.
- Neon provides PostgreSQL and applies Flyway migrations at app startup.
- Kafka publishing is disabled online when no durable free broker is available. Events
  still commit to the outbox and the full publisher runs in local Docker.

This is an honest degradation: the dashboard demonstrates payout and retry correctness,
while the repository and local environment demonstrate broker delivery.

## Neon

Create a database or project dedicated to Settlivo. Copy the host, database, role, and
password from Neon's connection details. Spring needs separate values:

```text
DATABASE_URL=jdbc:postgresql://<host>/<database>?sslmode=require
DATABASE_USERNAME=<role>
DATABASE_PASSWORD=<password>
```

The value must begin with `jdbc:postgresql://`, not `postgresql://` and not `jbdc:`.

For Flyway startup migrations, prefer Neon's direct connection hostname when the selected
plan exposes it. A pooled hostname can be used for application traffic, but transaction
poolers can restrict session-level behavior. Settlivo's idempotency lock is transaction
scoped, so it remains compatible with transaction pooling; test migrations before making
the pooled endpoint the only connection.

## Render

After merging the implementation PR, choose **New > Blueprint** in Render and select
`oranegonzales/settlivo`. The checked-in `render.yaml` creates the correctly configured
free Docker web service and prompts for the three database values. The equivalent manual
settings are:

| Setting | Value |
|---|---|
| Runtime | Docker |
| Branch | `main` |
| Dockerfile | `./Dockerfile` |
| Health check | `/actuator/health/readiness` |
| Auto-deploy | After CI checks pass |

Add the three database variables above, then add:

```text
SETTLIVO_MESSAGING_PUBLISHER_ENABLED=false
SETTLIVO_SECURITY_AUTH_MODE=PUBLIC_DEMO
DATABASE_POOL_MAX_SIZE=5
```

The smaller pool is intentional for a free serverless database. Render supplies `PORT`, so
do not create that variable manually.

## Adding Kafka later

Provision a Kafka-compatible broker, create `settlivo.payout.lifecycle.v1`, and configure:

```text
KAFKA_BOOTSTRAP_SERVERS=<broker-list>
SETTLIVO_MESSAGING_PUBLISHER_ENABLED=true
```

Managed brokers normally also require SASL and TLS properties. Add those as environment
variables mapped under `spring.kafka.properties` before enabling the worker. Do not paste
broker credentials into source, Compose, screenshots, logs, or pull requests.

## Post-deploy checks

1. Open `/actuator/health/readiness` and confirm `{"status":"UP"}`.
2. Open `/` and create a synthetic payout.
3. Replay the same request and confirm the same ID and `idempotencyReplayed: true`.
4. Check Render logs for migration errors without printing environment values.
5. Confirm Neon shows one payout, one idempotency record, and one outbox event.
