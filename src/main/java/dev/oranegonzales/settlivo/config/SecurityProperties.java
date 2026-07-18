package dev.oranegonzales.settlivo.config;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties("settlivo.security")
public record SecurityProperties(
        AuthMode authMode,
        String apiKey,
        @Min(1) @Max(10_000) int writeLimitPerMinute) {

    public SecurityProperties {
        authMode = authMode == null ? AuthMode.PUBLIC_DEMO : authMode;
        apiKey = apiKey == null ? "" : apiKey;
    }

    @AssertTrue(message = "SETTLIVO_API_KEY must contain at least 32 characters when API_KEY mode is enabled")
    public boolean isApiKeyConfigurationValid() {
        return authMode != AuthMode.API_KEY || apiKey.length() >= 32;
    }

    public enum AuthMode {
        PUBLIC_DEMO,
        API_KEY
    }
}
