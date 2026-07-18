package dev.oranegonzales.settlivo.provider;

import dev.oranegonzales.settlivo.config.ProviderProperties;
import dev.oranegonzales.settlivo.messaging.ProviderEventType;
import dev.oranegonzales.settlivo.messaging.SagaCommand;
import java.time.Duration;
import org.springframework.stereotype.Component;

@Component
public class SimulatedProviderGateway {

    private final ChaosProfileService chaosProfileService;
    private final ProviderCircuitBreakers circuitBreakers;
    private final ProviderProperties properties;

    public SimulatedProviderGateway(
            ChaosProfileService chaosProfileService,
            ProviderCircuitBreakers circuitBreakers,
            ProviderProperties properties) {
        this.chaosProfileService = chaosProfileService;
        this.circuitBreakers = circuitBreakers;
        this.properties = properties;
    }

    public ProviderOutcome execute(SagaCommand command) {
        ChaosProfile profile = chaosProfileService.get(command.provider());
        return circuitBreakers.execute(command.provider(), () -> invoke(command, profile));
    }

    private ProviderOutcome invoke(SagaCommand command, ChaosProfile profile) {
        if (profile.mode() == ProviderMode.OUTAGE) {
            throw new ProviderUnavailableException("Simulated provider outage");
        }
        applyDelay(profile.delayMs());
        boolean duplicate = profile.mode() == ProviderMode.DUPLICATE;
        String reference = reference(command);

        return switch (command.commandType()) {
            case RESERVE_FUNDS -> profile.mode() == ProviderMode.FAIL_RESERVATION
                    ? new ProviderOutcome(
                            ProviderEventType.FUNDS_RESERVATION_FAILED,
                            null,
                            "Provider rejected the reserve request",
                            duplicate)
                    : new ProviderOutcome(ProviderEventType.FUNDS_RESERVED, reference, null, duplicate);
            case SUBMIT_PAYOUT -> profile.mode() == ProviderMode.FAIL_SUBMISSION
                    ? new ProviderOutcome(
                            ProviderEventType.PAYOUT_SUBMISSION_FAILED,
                            reference,
                            "Provider rejected payout submission",
                            duplicate)
                    : new ProviderOutcome(ProviderEventType.PAYOUT_SUBMITTED, reference, null, duplicate);
            case CHECK_SETTLEMENT -> settlementOutcome(command, profile, reference, duplicate);
            case RELEASE_FUNDS -> profile.mode() == ProviderMode.FAIL_COMPENSATION
                    ? new ProviderOutcome(
                            ProviderEventType.FUNDS_RELEASE_FAILED,
                            reference,
                            "Provider could not release reserved funds",
                            duplicate)
                    : new ProviderOutcome(ProviderEventType.FUNDS_RELEASED, reference, null, duplicate);
        };
    }

    private ProviderOutcome settlementOutcome(
            SagaCommand command,
            ChaosProfile profile,
            String reference,
            boolean duplicate) {
        if (profile.mode() == ProviderMode.FAIL_SETTLEMENT) {
            return new ProviderOutcome(
                    ProviderEventType.SETTLEMENT_FAILED,
                    reference,
                    "Provider reported a failed settlement",
                    duplicate);
        }
        if (command.attempt() <= profile.settlementPendingChecks()) {
            return new ProviderOutcome(
                    ProviderEventType.SETTLEMENT_PENDING,
                    reference,
                    null,
                    duplicate);
        }
        return new ProviderOutcome(ProviderEventType.PAYOUT_SETTLED, reference, null, duplicate);
    }

    private void applyDelay(int delayMs) {
        long configuredMax = properties.maxSimulatedDelay().toMillis();
        long boundedDelay = Math.min(delayMs, configuredMax);
        if (boundedDelay <= 0) {
            return;
        }
        try {
            Thread.sleep(Duration.ofMillis(boundedDelay));
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new ProviderUnavailableException("Provider simulation was interrupted", exception);
        }
    }

    private String reference(SagaCommand command) {
        String compactId = command.sagaId().toString().replace("-", "").substring(0, 16);
        return "sim_" + command.provider().replace("sandbox-", "") + "_" + compactId;
    }
}
