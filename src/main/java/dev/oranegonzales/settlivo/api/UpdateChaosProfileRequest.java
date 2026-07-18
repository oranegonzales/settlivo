package dev.oranegonzales.settlivo.api;

import dev.oranegonzales.settlivo.provider.ProviderMode;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

public record UpdateChaosProfileRequest(
        @NotNull ProviderMode mode,
        @Min(0) @Max(5000) int delayMs,
        @Min(0) @Max(10) int settlementPendingChecks) {
}
