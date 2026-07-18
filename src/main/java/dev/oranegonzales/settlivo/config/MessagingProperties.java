package dev.oranegonzales.settlivo.config;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties("settlivo.messaging")
public record MessagingProperties(
        boolean enabled,
        @NotBlank String commandTopic,
        @NotBlank String providerEventTopic,
        @NotBlank String lifecycleTopic,
        @NotBlank String providerGroup,
        @NotBlank String orchestratorGroup,
        @Min(1) @Max(500) int batchSize,
        @NotNull Duration fixedDelay,
        @NotNull Duration publishTimeout,
        @NotNull Duration claimLease,
        @Min(1) @Max(100) int maxPublishAttempts) {
}
