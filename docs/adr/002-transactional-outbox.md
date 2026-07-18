# ADR 002: Publish payout events through a transactional outbox

- Status: accepted
- Date: 2026-07-18

## Context

Writing PostgreSQL and publishing Kafka in one request creates a dual-write problem. A
database commit can succeed while the broker send fails, or the broker send can succeed
while the database rolls back. Neither outcome is acceptable as a silent inconsistency.

## Decision

Persist a versioned event envelope in `outbox_events` in the same transaction as the
payout. A scheduled worker claims rows with `FOR UPDATE SKIP LOCKED`, an owner ID, and an
expiring lease. It publishes by payout ID as the Kafka key and then records completion.

After ten failed claims, the row moves to `FAILED` for operator investigation. An expired
`IN_FLIGHT` row is eligible for another claim.

## Consequences

- Database state and the intention to publish are atomic
- Broker outages do not make payout acceptance unavailable
- Delivery is at least once, not exactly once
- Consumers must record `eventId` before applying side effects
- Operators must monitor pending age, failure count, and failed rows
