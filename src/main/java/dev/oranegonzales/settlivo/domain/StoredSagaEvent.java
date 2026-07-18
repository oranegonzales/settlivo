package dev.oranegonzales.settlivo.domain;

import java.time.Instant;
import java.util.UUID;

public record StoredSagaEvent(
        UUID eventId,
        UUID sagaId,
        long sequenceNumber,
        SagaEventType type,
        SagaEventData data,
        Instant occurredAt) {
}
