package dev.oranegonzales.settlivo.domain;

import java.math.BigDecimal;
import java.util.UUID;

public record SagaEventData(
        UUID accountId,
        BigDecimal amount,
        String currency,
        String destinationToken,
        String provider,
        String providerReference,
        Integer attempt,
        String reason,
        UUID causationMessageId) {

    public static SagaEventData requested(
            UUID accountId,
            BigDecimal amount,
            String currency,
            String destinationToken,
            String provider) {
        return new SagaEventData(
                accountId,
                amount,
                currency,
                destinationToken,
                provider,
                null,
                null,
                null,
                null);
    }

    public static SagaEventData providerResult(
            String providerReference,
            Integer attempt,
            String reason,
            UUID causationMessageId) {
        return new SagaEventData(
                null,
                null,
                null,
                null,
                null,
                providerReference,
                attempt,
                reason,
                causationMessageId);
    }
}
