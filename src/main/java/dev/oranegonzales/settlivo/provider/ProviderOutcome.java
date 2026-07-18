package dev.oranegonzales.settlivo.provider;

import dev.oranegonzales.settlivo.messaging.ProviderEventType;

public record ProviderOutcome(
        ProviderEventType eventType,
        String providerReference,
        String reason,
        boolean duplicate) {
}
