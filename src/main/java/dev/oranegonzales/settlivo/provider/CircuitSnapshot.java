package dev.oranegonzales.settlivo.provider;

import java.time.Instant;

public record CircuitSnapshot(
        CircuitState state,
        int consecutiveFailures,
        Instant openUntil) {
}
