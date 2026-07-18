package dev.oranegonzales.settlivo.query;

import dev.oranegonzales.settlivo.domain.SagaStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record SagaView(
        UUID sagaId,
        SagaStatus status,
        UUID accountId,
        BigDecimal amount,
        String currency,
        String destinationToken,
        String provider,
        String providerReference,
        long version,
        int settlementChecks,
        String failureReason,
        Instant createdAt,
        Instant updatedAt) {
}
