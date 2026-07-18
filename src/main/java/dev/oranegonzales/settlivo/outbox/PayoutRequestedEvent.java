package dev.oranegonzales.settlivo.outbox;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record PayoutRequestedEvent(
        UUID eventId,
        String eventType,
        int schemaVersion,
        Instant occurredAt,
        String aggregateType,
        UUID aggregateId,
        PayoutRequestedData data) {

    public static final String EVENT_TYPE = "payout.requested";
    public static final int SCHEMA_VERSION = 1;

    public record PayoutRequestedData(
            UUID payoutId,
            UUID accountId,
            BigDecimal amount,
            String currency,
            String destinationToken) {
    }
}
