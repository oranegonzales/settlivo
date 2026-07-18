# Deployment

## Required services

A complete Settlivo deployment requires:

- One Docker-capable web service
- PostgreSQL 15 or newer
- A Kafka-compatible broker reachable from the web service

Disabling messaging leaves newly created sagas in `REQUESTED`, so a public demonstration
should configure Kafka instead of presenting a partially working workflow.

## PostgreSQL

Create a database dedicated to Settlivo and configure:

```text
DATABASE_URL=jdbc:postgresql://<host>/<database>?sslmode=require
DATABASE_USERNAME=<role>
DATABASE_PASSWORD=<password>
```

The URL must begin with `jdbc:postgresql://`.

Flyway applies the schema during startup. Use a direct database hostname for migrations
when the provider offers both direct and transaction-pooled endpoints.

## Kafka

Configure at minimum:

```text
KAFKA_BOOTSTRAP_SERVERS=<broker-list>
SETTLIVO_MESSAGING_ENABLED=true
```

For SASL over TLS, Spring Boot accepts environment variables such as:

```text
SPRING_KAFKA_PROPERTIES_SECURITY_PROTOCOL=SASL_SSL
SPRING_KAFKA_PROPERTIES_SASL_MECHANISM=PLAIN
SPRING_KAFKA_PROPERTIES_SASL_JAAS_CONFIG=<provider-jaas-value>
```

Keep broker credentials in the hosting platform's secret manager. Never commit them.

The application creates its three topics through Kafka Admin when the broker identity has
topic-creation permission. Otherwise, create them manually with at least three partitions:

```text
settlivo.saga.commands.v1
settlivo.provider.events.v1
settlivo.saga.lifecycle.v1
```

## Render blueprint

After the implementation is merged, choose **New > Blueprint** in Render and select
`oranegonzales/settlivo`. The checked-in `render.yaml` configures the Docker service and
prompts for database and Kafka values.

Manual settings:

| Setting | Value |
|---|---|
| Runtime | Docker |
| Branch | `main` |
| Dockerfile | `./Dockerfile` |
| Health check | `/actuator/health/readiness` |
| Auto-deploy | After CI checks pass |

Add:

```text
DATABASE_POOL_MAX_SIZE=5
SETTLIVO_MESSAGING_ENABLED=true
SETTLIVO_SECURITY_AUTH_MODE=PUBLIC_DEMO
```

Render supplies `PORT` automatically.

## Post-deployment verification

1. Open `/actuator/health/readiness` and confirm `UP`.
2. Open `/api/v1/chaos/providers` and confirm the three sandbox providers.
3. Create a synthetic saga.
4. Poll `/api/v1/sagas/{id}` until it reaches `SETTLED`.
5. Confirm lifecycle events exist on `settlivo.saga.lifecycle.v1`.
6. Repeat the start request using the same idempotency key.
7. Confirm the existing saga ID is returned.
8. Run a failed-settlement scenario and confirm it reaches `COMPENSATED`.

## Production warning

The checked-in deployment remains a synthetic portfolio environment. Do not connect it to
real payment credentials, bank accounts, wallets, cards, or customer data.
