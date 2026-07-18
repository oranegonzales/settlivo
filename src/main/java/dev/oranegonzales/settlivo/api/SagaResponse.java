package dev.oranegonzales.settlivo.api;

import dev.oranegonzales.settlivo.domain.SagaStatus;
import dev.oranegonzales.settlivo.domain.StoredSagaEvent;
import dev.oranegonzales.settlivo.query.SagaView;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record SagaResponse(
        UUID id,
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
        Instant updatedAt,
        boolean idempotencyReplayed,
        List<SagaEventResponse> events) {

    public static SagaResponse from(SagaView view, boolean replayed, List<StoredSagaEvent> events) {
        return new SagaResponse(
                view.sagaId(),
                view.status(),
                view.accountId(),
                view.amount(),
                view.currency(),
                view.destinationToken(),
                view.provider(),
                view.providerReference(),
                view.version(),
                view.settlementChecks(),
                view.failureReason(),
                view.createdAt(),
                view.updatedAt(),
                replayed,
                events.stream().map(SagaEventResponse::from).toList());
    }

    public static SagaResponse summary(SagaView view) {
        return from(view, false, List.of());
    }
}
