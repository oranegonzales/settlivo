package dev.oranegonzales.settlivo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.oranegonzales.settlivo.config.ProviderProperties;
import dev.oranegonzales.settlivo.provider.CircuitOpenException;
import dev.oranegonzales.settlivo.provider.CircuitState;
import dev.oranegonzales.settlivo.provider.ProviderCircuitBreakers;
import dev.oranegonzales.settlivo.provider.ProviderUnavailableException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

class ProviderCircuitBreakersTest {

    @Test
    void opensAfterTheConfiguredFailureThreshold() {
        Clock clock = Clock.fixed(Instant.parse("2026-07-18T12:00:00Z"), ZoneOffset.UTC);
        var properties = new ProviderProperties(2, Duration.ofSeconds(30), Duration.ofSeconds(5));
        var breakers = new ProviderCircuitBreakers(properties, clock);

        assertThatThrownBy(() -> breakers.execute("sandbox-bank", this::fail))
                .isInstanceOf(ProviderUnavailableException.class);
        assertThatThrownBy(() -> breakers.execute("sandbox-bank", this::fail))
                .isInstanceOf(ProviderUnavailableException.class);
        assertThat(breakers.snapshot("sandbox-bank").state()).isEqualTo(CircuitState.OPEN);
        assertThatThrownBy(() -> breakers.execute("sandbox-bank", () -> "ok"))
                .isInstanceOf(CircuitOpenException.class);
    }

    private String fail() {
        throw new ProviderUnavailableException("offline");
    }
}
