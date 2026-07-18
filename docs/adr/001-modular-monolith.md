# ADR 001: Begin as a modular saga monolith

- Status: accepted
- Date: 2026-07-18

## Context

The saga API, event store, provider simulator, Kafka listeners, query projection, and
recovery endpoints have different responsibilities. Splitting them into separate
deployables would add network and deployment failure modes before this portfolio system
has separate teams or scaling evidence.

## Decision

Use one Spring Boot deployable with strict package boundaries. Kafka contracts remain
versioned, and provider interaction stays behind commands and events so the simulator or
orchestrator can be extracted later.

## Consequences

- One repository, release, and Flyway migration sequence
- Local reproduction with one Docker Compose command
- Database transactions can cover stream append, projection, inbox, and outbox
- Independent scaling requires a future extraction
- Package and message-contract discipline remains mandatory
