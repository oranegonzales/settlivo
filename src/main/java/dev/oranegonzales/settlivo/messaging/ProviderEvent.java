package dev.oranegonzales.settlivo.messaging;

import java.time.Instant;
import java.util.UUID;

public record ProviderEvent(
        UUID messageId,
        UUID causationMessageId,
        int schemaVersion,
        Instant occurredAt,
        UUID sagaId,
        String provider,
        SagaCommandType commandType,
        ProviderEventType eventType,
        int attempt,
        ProviderEventData data) {

    public static final int SCHEMA_VERSION = 1;
}
