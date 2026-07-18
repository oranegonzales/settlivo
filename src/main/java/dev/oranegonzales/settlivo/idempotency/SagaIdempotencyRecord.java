package dev.oranegonzales.settlivo.idempotency;

import java.time.Instant;
import java.util.UUID;

public record SagaIdempotencyRecord(
        String key,
        String requestHash,
        UUID sagaId,
        Instant createdAt) {
}
