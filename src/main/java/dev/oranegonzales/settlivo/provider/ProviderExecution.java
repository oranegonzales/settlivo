package dev.oranegonzales.settlivo.provider;

import dev.oranegonzales.settlivo.messaging.ProviderEvent;

public record ProviderExecution(
        ProviderEvent event,
        boolean duplicate) {
}
