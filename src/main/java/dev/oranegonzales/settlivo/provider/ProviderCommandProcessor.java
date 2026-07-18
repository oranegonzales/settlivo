package dev.oranegonzales.settlivo.provider;

import dev.oranegonzales.settlivo.messaging.ProviderEvent;
import dev.oranegonzales.settlivo.messaging.ProviderEventData;
import dev.oranegonzales.settlivo.messaging.ProviderEventType;
import dev.oranegonzales.settlivo.messaging.SagaCommand;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.UUID;
import org.springframework.stereotype.Service;

@Service
public class ProviderCommandProcessor {

    private final SimulatedProviderGateway providerGateway;
    private final Clock clock;

    public ProviderCommandProcessor(SimulatedProviderGateway providerGateway, Clock clock) {
        this.providerGateway = providerGateway;
        this.clock = clock;
    }

    public ProviderExecution process(SagaCommand command) {
        ProviderOutcome outcome;
        try {
            outcome = providerGateway.execute(command);
        } catch (ProviderUnavailableException | CircuitOpenException exception) {
            outcome = new ProviderOutcome(
                    ProviderEventType.PROVIDER_UNAVAILABLE,
                    command.data().providerReference(),
                    exception.getMessage(),
                    false);
        }

        UUID eventId = deterministicEventId(command.messageId(), outcome.eventType());
        ProviderEvent event = new ProviderEvent(
                eventId,
                command.messageId(),
                ProviderEvent.SCHEMA_VERSION,
                clock.instant(),
                command.sagaId(),
                command.provider(),
                command.commandType(),
                outcome.eventType(),
                command.attempt(),
                new ProviderEventData(outcome.providerReference(), outcome.reason()));
        return new ProviderExecution(event, outcome.duplicate());
    }

    private UUID deterministicEventId(UUID commandId, ProviderEventType eventType) {
        String seed = commandId + ":" + eventType.name();
        return UUID.nameUUIDFromBytes(seed.getBytes(StandardCharsets.UTF_8));
    }
}
