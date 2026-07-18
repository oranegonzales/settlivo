# ADR 003: Use event sourcing with a CQRS projection

- Status: accepted
- Date: 2026-07-18

## Context

Payout orchestration decisions depend on how the workflow reached its current state.
Overwriting one mutable status row would hide the facts needed to diagnose duplicate,
delayed, compensated, and manually recovered executions.

## Decision

Store every accepted lifecycle fact in `payout_saga_events`. Rehydrate `PayoutSaga` from
the ordered stream before applying a provider event. Use `saga_streams.current_version` for
optimistic concurrency. Maintain `payout_saga_views` as a separate query projection.

## Consequences

- Complete, immutable workflow history
- Deterministic transition validation and audit-friendly timelines
- Fast query endpoints without reading every event
- Projection repair is possible from the event stream
- Event schemas require compatibility discipline
- Stream growth and snapshot strategy must be revisited at production scale
