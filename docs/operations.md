# Operations

## Health and metrics

- `/actuator/health/liveness` indicates that the process can run.
- `/actuator/health/readiness` includes database readiness without exposing details.
- `/actuator/prometheus` emits Micrometer metrics, including
  `settlivo_outbox_published_total` and `settlivo_outbox_publish_failures_total`.

Restrict the Prometheus endpoint at the network layer in a non-demo deployment.

## Useful database checks

```sql
SELECT status, count(*)
FROM outbox_events
GROUP BY status
ORDER BY status;

SELECT id, event_type, attempts, occurred_at, last_error
FROM outbox_events
WHERE status = 'FAILED'
ORDER BY occurred_at;

SELECT now() - min(occurred_at) AS oldest_pending_age
FROM outbox_events
WHERE status IN ('PENDING', 'IN_FLIGHT');
```

Alert on failed rows, a rising publication-failure counter, or pending age above the
delivery objective. Do not alert only on queue depth; bursts can increase depth without
violating delivery latency.

## Recovery

Fix the broker, credentials, topic, or payload issue before replaying a failed event. An
operator-approved replay can change `FAILED` back to `PENDING` and clear `last_error`.
Never mark a row `PUBLISHED` manually unless broker evidence proves delivery and consumer
handling is understood.

## Safe schema changes

1. Add an immutable Flyway migration; never edit a migration already applied online.
2. Make additive, backward-compatible changes before deploying code that uses them.
3. Backfill in bounded batches outside request transactions.
4. Add restrictive constraints only after old and new versions no longer violate them.
