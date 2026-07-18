package dev.oranegonzales.settlivo.config;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties("settlivo.provider")
public record ProviderProperties(
        @Min(1) @Max(20) int failureThreshold,
        @NotNull Duration circuitOpenDuration,
        @NotNull Duration maxSimulatedDelay) {
}
