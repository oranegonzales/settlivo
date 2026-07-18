# Architecture

## Scope

Settlivo models orchestration across synthetic payment providers. It owns workflow state,
command scheduling, failure recovery, compensation, and operator replay. It does not own a
real monetary ledger, custody, bank credentials, identity verification, or real settlement.

## Source of truth

`payout_saga_events` is the source of truth. A saga is reconstructed by reading its events
in sequence order and applying them to `PayoutSaga`. `saga_streams.current_version` provides
optimistic concurrency. An append succeeds only when the stored version matches the version
used to make the decision.

The API reads `payout_saga_views`, a separate CQRS projection. The projection can be deleted
and rebuilt from the event stream without losing workflow history.

## Creation path

1. The API validates synthetic destination and provider identifiers.
2. The request is normalized and hashed.
3. `saga_idempotency` attempts a unique insert for the supplied key.
4. A repeated key with the same hash returns the existing saga.
5. A repeated key with a different hash returns HTTP 409.
6. A new stream appends `PAYOUT_REQUESTED` at sequence 1.
7. The CQRS projection is updated in the same database transaction.
8. A `RESERVE_FUNDS` command is stored in `message_outbox`.

This path does not use advisory locks. The unique idempotency insert and expected stream
version are the concurrency controls.

## Orchestration path

```mermaid
stateDiagram-v2
    [*] --> REQUESTED
    REQUESTED --> FUNDS_RESERVED: reserve succeeds
    REQUESTED --> FAILED: reserve fails
    FUNDS_RESERVED --> SUBMITTED: submit succeeds
    FUNDS_RESERVED --> SUBMISSION_FAILED: submit fails
    SUBMITTED --> SETTLEMENT_PENDING: provider pending
    SETTLEMENT_PENDING --> SETTLED: settlement succeeds
    SUBMITTED --> SETTLEMENT_FAILED: settlement fails
    SETTLEMENT_PENDING --> SETTLEMENT_FAILED: checks exhausted
    SUBMISSION_FAILED --> COMPENSATING
    SETTLEMENT_FAILED --> COMPENSATING
    COMPENSATING --> COMPENSATED: release succeeds
    COMPENSATING --> MANUAL_REVIEW: release fails
    MANUAL_REVIEW --> COMPENSATED: replay succeeds
```

Every command includes a unique message ID, saga ID, provider, attempt number, and the data
required by the provider. Provider events include the command ID as causation data.

## Kafka topology

| Topic | Producer | Consumer |
|---|---|---|
| `settlivo.saga.commands.v1` | Transactional outbox | Provider simulator |
| `settlivo.provider.events.v1` | Provider simulator | Saga orchestrator |
| `settlivo.saga.lifecycle.v1` | Transactional outbox | Observability consumers |

The provider-event consumer inserts `messageId` into `processed_messages` in the same
transaction that appends the saga event. A duplicate insert affects zero rows, so duplicate
provider delivery cannot repeat a transition.

## Settlement polling

A successful submission schedules `CHECK_SETTLEMENT` after the configured delay. A pending
provider response schedules the next numbered attempt. If the maximum count is reached,
the saga appends `SETTLEMENT_FAILED` and begins compensation.

## Compensation

Submission and settlement failures happen after funds were reserved. Settlivo appends
`COMPENSATION_REQUESTED` and sends `RELEASE_FUNDS`. A successful release ends as
`COMPENSATED`. A failed release ends as `MANUAL_REVIEW` and stores a new release command in
`dead_letters`.

An operator fixes or resets the provider before replaying the letter. Successful replay
moves the saga from `MANUAL_REVIEW` to `COMPENSATED`.

## Circuit breakers

Each provider has an independent in-process circuit breaker. Technical failures increment
the consecutive-failure count. At the threshold, the circuit opens for the configured
duration. Calls fail fast while open. The first call after the duration is the half-open
probe. Success closes the circuit and failure opens it again.

Business outcomes such as rejected settlement do not open the circuit because the provider
was reachable and returned a valid result.

## Failure matrix

| Failure | Outcome |
|---|---|
| API stops before commit | No stream or command exists; the client retries safely |
| API stops after commit before response | Idempotent replay returns the existing saga |
| Kafka is unavailable | Commands remain in the outbox for bounded retry |
| Outbox attempts are exhausted | Original message enters `dead_letters` |
| Provider command is delivered twice | Deterministic provider event ID is processed once |
| Provider reports pending | A delayed settlement check is queued |
| Submission or settlement fails | Reserved funds are released through compensation |
| Compensation fails | Saga enters `MANUAL_REVIEW` with replayable work |
| Concurrent consumers advance one saga | Expected-version append allows one writer |

## Consistency model

The event append, query projection update, processed-message record, and follow-up outbox
message share one PostgreSQL transaction. Kafka delivery remains at least once. The inbox
and deterministic provider event IDs make repeated delivery safe for this service.
