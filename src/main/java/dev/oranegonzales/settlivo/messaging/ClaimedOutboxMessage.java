package dev.oranegonzales.settlivo.messaging;

import java.util.UUID;

public record ClaimedOutboxMessage(
        UUID id,
        String topic,
        String messageKey,
        String messageType,
        String payload,
        int attempts) {
}
