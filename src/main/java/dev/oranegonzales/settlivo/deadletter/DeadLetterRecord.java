package dev.oranegonzales.settlivo.deadletter;

import com.fasterxml.jackson.databind.JsonNode;
import java.time.Instant;
import java.util.UUID;

public record DeadLetterRecord(
        UUID id,
        String sourceTopic,
        String messageKey,
        JsonNode payload,
        String category,
        String reason,
        String status,
        int replayCount,
        Instant createdAt,
        Instant replayedAt) {
}
