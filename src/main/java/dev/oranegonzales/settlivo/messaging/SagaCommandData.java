package dev.oranegonzales.settlivo.messaging;

import java.math.BigDecimal;
import java.util.UUID;

public record SagaCommandData(
        UUID accountId,
        BigDecimal amount,
        String currency,
        String destinationToken,
        String providerReference) {
}
