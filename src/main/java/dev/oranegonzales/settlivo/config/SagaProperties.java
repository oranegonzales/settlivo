package dev.oranegonzales.settlivo.config;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties("settlivo.saga")
public record SagaProperties(
        @NotNull Duration settlementPollDelay,
        @Min(1) @Max(20) int maxSettlementChecks) {
}
