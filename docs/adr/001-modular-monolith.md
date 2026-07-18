# ADR 001: Begin as a modular monolith

- Status: accepted
- Date: 2026-07-18

## Context

The payout acceptance transaction and outbox publication have different runtime behavior,
but this portfolio system has one owner and modest traffic. Multiple deployables would add
network, deployment, and local-development failure modes before they solve a demonstrated
scaling or ownership problem.

## Decision

Use one Spring Boot deployable with package boundaries for API, domain, idempotency,
persistence, outbox, security, and support. Keep the event envelope versioned and keep
Kafka behind the outbox publisher so a later extraction does not change the payout write
contract.

## Consequences

- One repository, release, database migration sequence, and operational dashboard
- Simple local reproduction and transaction ownership
- Independent worker scaling is not available until the publisher is extracted
- Package and event-contract discipline is required to avoid accidental coupling
