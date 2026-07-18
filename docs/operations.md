# Operations

## Health and metrics

- `/actuator/health/liveness` reports process liveness.
- `/actuator/health/readiness` reports application readiness.
- `/actuator/prometheus` exposes Micrometer metrics.
- `settlivo_outbox_published_total` counts published messages.
- `settlivo_outbox_publish_failures_total` counts broker publication failures.

Protect the Prometheus endpoint at the network layer outside the public sandbox.

## Database checks

Count sagas by state:

```sql
SELECT status, count(*)
FROM payout_saga_views
GROUP BY status
ORDER BY status;
```

Find stale nonterminal sagas:

```sql
SELECT saga_id, status, version, updated_at
FROM payout_saga_views
WHERE status NOT IN ('SETTLED', 'COMPENSATED', 'FAILED', 'MANUAL_REVIEW')
  AND updated_at < now() - interval '2 minutes'
ORDER BY updated_at;
```

Inspect command delivery:

```sql
SELECT status, count(*), min(available_at) AS oldest_available
FROM message_outbox
GROUP BY status
ORDER BY status;
```

Inspect open dead letters:

```sql
SELECT id, category, source_topic, reason, created_at
FROM dead_letters
WHERE status = 'OPEN'
ORDER BY created_at;
```

Inspect a saga stream:

```sql
SELECT sequence_number, event_type, event_data, occurred_at
FROM payout_saga_events
WHERE saga_id = '<saga-id>'
ORDER BY sequence_number;
```

## Alerts

Alert on:

- Any open `MANUAL_COMPENSATION` dead letter
- An increasing count of `DEAD` outbox messages
- A nonterminal saga older than the workflow objective
- Repeated circuit-open status for one provider
- A sustained outbox publication-failure rate

Queue depth alone is not enough because a short burst can be healthy while oldest-message
age remains within the objective.

## Dead-letter recovery

1. Read the dead-letter category, reason, source topic, and payload.
2. Fix the broker, provider profile, malformed contract, or application defect.
3. Confirm replay will not contact a real provider.
4. Submit `POST /api/v1/dead-letters/{id}/replay`.
5. Watch the saga timeline and outbox state.
6. Confirm the saga reaches a valid terminal state.

The replay endpoint changes the letter to `REPLAYED` and places its payload back into the
transactional outbox. It never edits saga history.

## Circuit recovery

The circuit moves to half-open automatically after `SETTLIVO_PROVIDER_CIRCUIT_OPEN_DURATION`.
Updating or resetting a chaos profile also resets that provider's circuit immediately.

## Safe schema changes

1. Add a new Flyway migration after version 1 has been merged or deployed.
2. Make event and message contracts backward compatible.
3. Deploy readers that tolerate the new field before writers require it.
4. Backfill projections in bounded batches.
5. Add restrictive constraints only after old data complies.

Never edit an already applied migration in a deployed environment.
