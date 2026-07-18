package dev.oranegonzales.settlivo.application;

import dev.oranegonzales.settlivo.config.MessagingProperties;
import dev.oranegonzales.settlivo.domain.PayoutSaga;
import dev.oranegonzales.settlivo.messaging.OutboxService;
import dev.oranegonzales.settlivo.messaging.SagaCommand;
import dev.oranegonzales.settlivo.messaging.SagaCommandData;
import dev.oranegonzales.settlivo.messaging.SagaCommandType;
import java.time.Clock;
import java.time.Duration;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
public class SagaCommandDispatcher {

    private final OutboxService outboxService;
    private final MessagingProperties messagingProperties;
    private final Clock clock;

    public SagaCommandDispatcher(
            OutboxService outboxService,
            MessagingProperties messagingProperties,
            Clock clock) {
        this.outboxService = outboxService;
        this.messagingProperties = messagingProperties;
        this.clock = clock;
    }

    public SagaCommand dispatch(
            PayoutSaga saga,
            SagaCommandType commandType,
            int attempt,
            Duration delay) {
        SagaCommand command = create(saga, commandType, attempt);
        outboxService.enqueue(
                messagingProperties.commandTopic(),
                saga.getId().toString(),
                commandType.name(),
                command,
                delay);
        return command;
    }

    public SagaCommand create(PayoutSaga saga, SagaCommandType commandType, int attempt) {
        return new SagaCommand(
                UUID.randomUUID(),
                SagaCommand.SCHEMA_VERSION,
                clock.instant(),
                saga.getId(),
                saga.getProvider(),
                commandType,
                attempt,
                new SagaCommandData(
                        saga.getAccountId(),
                        saga.getAmount(),
                        saga.getCurrency(),
                        saga.getDestinationToken(),
                        saga.getProviderReference()));
    }
}
