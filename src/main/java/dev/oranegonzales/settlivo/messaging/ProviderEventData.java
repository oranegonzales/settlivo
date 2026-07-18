package dev.oranegonzales.settlivo.messaging;

public record ProviderEventData(
        String providerReference,
        String reason) {
}
