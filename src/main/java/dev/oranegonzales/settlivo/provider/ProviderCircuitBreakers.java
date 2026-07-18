package dev.oranegonzales.settlivo.provider;

import dev.oranegonzales.settlivo.config.ProviderProperties;
import java.time.Clock;
import java.time.Instant;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import org.springframework.stereotype.Component;

@Component
public class ProviderCircuitBreakers {

    private final ConcurrentHashMap<String, Breaker> breakers = new ConcurrentHashMap<>();
    private final ProviderProperties properties;
    private final Clock clock;

    public ProviderCircuitBreakers(ProviderProperties properties, Clock clock) {
        this.properties = properties;
        this.clock = clock;
    }

    public <T> T execute(String provider, Supplier<T> action) {
        return breakers.computeIfAbsent(provider, ignored -> new Breaker()).execute(provider, action);
    }

    public CircuitSnapshot snapshot(String provider) {
        return breakers.computeIfAbsent(provider, ignored -> new Breaker()).snapshot();
    }

    public void reset(String provider) {
        breakers.remove(provider);
    }

    private final class Breaker {

        private int consecutiveFailures;
        private Instant openUntil;

        synchronized <T> T execute(String provider, Supplier<T> action) {
            Instant now = clock.instant();
            if (isOpen(now)) {
                throw new CircuitOpenException(provider);
            }
            try {
                T result = action.get();
                consecutiveFailures = 0;
                openUntil = null;
                return result;
            } catch (RuntimeException exception) {
                consecutiveFailures++;
                if (consecutiveFailures >= properties.failureThreshold()) {
                    openUntil = now.plus(properties.circuitOpenDuration());
                }
                throw exception;
            }
        }

        synchronized CircuitSnapshot snapshot() {
            Instant now = clock.instant();
            CircuitState state;
            if (isOpen(now)) {
                state = CircuitState.OPEN;
            } else if (consecutiveFailures >= properties.failureThreshold()) {
                state = CircuitState.HALF_OPEN;
            } else {
                state = CircuitState.CLOSED;
            }
            return new CircuitSnapshot(state, consecutiveFailures, openUntil);
        }

        private boolean isOpen(Instant now) {
            return openUntil != null && openUntil.isAfter(now);
        }
    }
}
