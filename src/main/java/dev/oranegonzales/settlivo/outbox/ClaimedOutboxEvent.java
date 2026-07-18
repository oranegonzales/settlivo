package dev.oranegonzales.settlivo.outbox;

import java.util.UUID;

public record ClaimedOutboxEvent(
        UUID id,
        UUID aggregateId,
        String eventType,
        String payload,
        int attempts) {
}
