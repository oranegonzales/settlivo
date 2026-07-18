# Architecture

## Scope

Settlivo models the reliable acceptance and event publication of synthetic payout
requests. It does not model custody, payment-rail integration, identity verification, or
real-money settlement. Those boundaries are intentional: the repository focuses on the
failure modes a backend engineer must handle before integrating a rail.

## Write path

1. The API validates amount, currency, destination token, and `Idempotency-Key`.
2. The application normalizes the decimal amount and hashes the business request.
3. PostgreSQL takes a transaction-scoped advisory lock derived from the key.
4. If the key already exists with the same hash, the existing payout is returned.
5. If the key exists with another hash, the transaction fails with HTTP 409.
6. Otherwise, the payout, request fingerprint, and versioned outbox event are committed
   atomically.
7. The outbox worker leases pending rows with `FOR UPDATE SKIP LOCKED` and publishes them
   to Kafka outside the database transaction.
8. A successful send marks the event `PUBLISHED`; a failed send releases it for retry and
   records a bounded diagnostic message.

## Guarantees and limits

| Concern | Guarantee | Deliberate limit |
|---|---|---|
| Client retry | Same key + same payload returns one payout | Keys are scoped to this service |
| Key misuse | Same key + different payload returns 409 | Records do not currently expire |
| Database/event atomicity | Payout and event commit together | Kafka is not part of the DB transaction |
| Worker concurrency | Expiring leases and row skipping prevent normal double claims | A crash after send can still redeliver |
| Delivery | At least once | Consumers must deduplicate by `eventId` |
| Ordering | Kafka key is the payout ID | No ordering is promised across payouts |
| Public access | Synthetic-only payload and bounded writes | Gateway identity/rate limits are required for real use |

## Why PostgreSQL advisory locks

The lock serializes only requests that share an idempotency key. It is held by the same
database transaction and releases automatically on commit or rollback, so a crashed
application cannot strand it. A 64-bit hash collision would only serialize unrelated keys;
the authoritative full key and SHA-256 request hash remain in the table, so a collision
cannot return the wrong payout.

## Why a modular monolith

The API, payout transaction, and publisher are separate packages and transaction
boundaries inside one deployable unit. This keeps local operation, schema evolution, and
incident diagnosis simple. The versioned Kafka contract is the extraction seam: the
publisher or a downstream processor can become a separate service if traffic or ownership
requires it.

## Failure scenarios

| Failure | Outcome |
|---|---|
| API process dies before commit | Neither payout nor event exists; client safely retries |
| API process dies after commit before response | Client retry returns the committed payout |
| Kafka is unavailable | Payout remains accepted and event remains pending |
| Worker dies while holding a claim | Another worker reclaims it after `locked_until` |
| Worker dies after Kafka send, before DB acknowledgement | Event may be delivered again |
| Invalid or real-looking destination data | Request is rejected before persistence |
