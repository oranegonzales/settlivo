package dev.oranegonzales.settlivo.messaging;

public record FailedOutboxMessage(
        String topic,
        String messageKey,
        String payload,
        boolean dead) {
}
