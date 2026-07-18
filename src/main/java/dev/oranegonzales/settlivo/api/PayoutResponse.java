package dev.oranegonzales.settlivo.api;

import dev.oranegonzales.settlivo.domain.PayoutStatus;
import dev.oranegonzales.settlivo.persistence.PayoutEntity;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record PayoutResponse(
        UUID id,
        UUID accountId,
        BigDecimal amount,
        String currency,
        String destinationToken,
        PayoutStatus status,
        Instant createdAt,
        boolean idempotencyReplayed) {

    public static PayoutResponse from(PayoutEntity payout, boolean idempotencyReplayed) {
        return new PayoutResponse(
                payout.getId(),
                payout.getAccountId(),
                payout.getAmount(),
                payout.getCurrency(),
                payout.getDestinationToken(),
                payout.getStatus(),
                payout.getCreatedAt(),
                idempotencyReplayed);
    }
}
