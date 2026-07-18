package dev.oranegonzales.settlivo.api;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.UUID;

public record CreateSagaRequest(
        @NotNull UUID accountId,
        @NotNull
        @DecimalMin("0.01")
        @DecimalMax("1000000.00")
        @Digits(integer = 18, fraction = 2)
        BigDecimal amount,
        @NotBlank
        @Pattern(regexp = "[A-Z]{3}", message = "must be a three-letter uppercase ISO currency code")
        String currency,
        @NotBlank
        @Size(max = 128)
        @Pattern(
                regexp = "demo_[A-Za-z0-9_-]+",
                message = "must be a synthetic token beginning with demo_")
        String destinationToken,
        @NotBlank
        @Pattern(
                regexp = "sandbox-[a-z0-9-]{3,32}",
                message = "must identify a sandbox provider")
        String provider) {
}
