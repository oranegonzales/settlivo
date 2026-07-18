package dev.oranegonzales.settlivo.api;

import dev.oranegonzales.settlivo.provider.ChaosProfile;
import dev.oranegonzales.settlivo.provider.CircuitSnapshot;
import dev.oranegonzales.settlivo.provider.CircuitState;
import dev.oranegonzales.settlivo.provider.ProviderMode;
import java.time.Instant;

public record ChaosProfileResponse(
        String provider,
        ProviderMode mode,
        int delayMs,
        int settlementPendingChecks,
        CircuitState circuitState,
        int consecutiveFailures,
        Instant circuitOpenUntil,
        Instant updatedAt) {

    public static ChaosProfileResponse from(ChaosProfile profile, CircuitSnapshot circuit) {
        return new ChaosProfileResponse(
                profile.provider(),
                profile.mode(),
                profile.delayMs(),
                profile.settlementPendingChecks(),
                circuit.state(),
                circuit.consecutiveFailures(),
                circuit.openUntil(),
                profile.updatedAt());
    }
}
