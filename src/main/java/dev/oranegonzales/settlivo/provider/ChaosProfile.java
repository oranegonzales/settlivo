package dev.oranegonzales.settlivo.provider;

import java.time.Instant;

public record ChaosProfile(
        String provider,
        ProviderMode mode,
        int delayMs,
        int settlementPendingChecks,
        Instant updatedAt) {

    public static ChaosProfile normal(String provider, Instant now) {
        return new ChaosProfile(provider, ProviderMode.NORMAL, 0, 1, now);
    }
}
