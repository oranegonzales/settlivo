package dev.oranegonzales.settlivo.api;

import dev.oranegonzales.settlivo.domain.SagaEventData;
import dev.oranegonzales.settlivo.domain.SagaEventType;
import dev.oranegonzales.settlivo.domain.StoredSagaEvent;
import java.time.Instant;
import java.util.UUID;

public record SagaEventResponse(
        UUID eventId,
        long sequenceNumber,
        SagaEventType type,
        SagaEventData data,
        Instant occurredAt) {

    public static SagaEventResponse from(StoredSagaEvent event) {
        return new SagaEventResponse(
                event.eventId(),
                event.sequenceNumber(),
                event.type(),
                event.data(),
                event.occurredAt());
    }
}
