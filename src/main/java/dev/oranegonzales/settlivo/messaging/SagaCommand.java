package dev.oranegonzales.settlivo.messaging;

import java.time.Instant;
import java.util.UUID;

public record SagaCommand(
        UUID messageId,
        int schemaVersion,
        Instant occurredAt,
        UUID sagaId,
        String provider,
        SagaCommandType commandType,
        int attempt,
        SagaCommandData data) {

    public static final int SCHEMA_VERSION = 1;
}
