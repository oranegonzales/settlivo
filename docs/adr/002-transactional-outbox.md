# ADR 002: Dispatch saga messages through a transactional outbox

- Status: accepted
- Date: 2026-07-18

## Context

Appending a saga event and publishing a Kafka command directly creates a dual-write gap.
Either write can succeed while the other fails.

## Decision

Insert commands and lifecycle messages into `message_outbox` in the same transaction that
advances the saga. A scheduled worker claims ready rows with an owner and expiring lease,
publishes them, and records completion. Delayed settlement checks use `available_at`.

After the configured number of failures, the original topic, key, and payload enter
`dead_letters` for operator-approved replay.

## Consequences

- Event state and the intention to publish commit atomically
- Kafka outages do not erase commands
- Delivery remains at least once
- Consumers must deduplicate messages before applying effects
- Operators must monitor oldest-ready age and open dead letters
