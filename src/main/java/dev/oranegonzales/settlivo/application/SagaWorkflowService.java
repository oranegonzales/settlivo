package dev.oranegonzales.settlivo.application;

import dev.oranegonzales.settlivo.config.MessagingProperties;
import dev.oranegonzales.settlivo.config.SagaProperties;
import dev.oranegonzales.settlivo.deadletter.DeadLetterService;
import dev.oranegonzales.settlivo.domain.InvalidSagaTransitionException;
import dev.oranegonzales.settlivo.domain.NewSagaEvent;
import dev.oranegonzales.settlivo.domain.PayoutSaga;
import dev.oranegonzales.settlivo.domain.SagaEventData;
import dev.oranegonzales.settlivo.domain.SagaEventType;
import dev.oranegonzales.settlivo.eventstore.SagaEventStore;
import dev.oranegonzales.settlivo.messaging.ProcessedMessageDao;
import dev.oranegonzales.settlivo.messaging.ProviderEvent;
import dev.oranegonzales.settlivo.messaging.SagaCommand;
import dev.oranegonzales.settlivo.messaging.SagaCommandType;
import java.time.Clock;
import java.time.Duration;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SagaWorkflowService {

    private static final String CONSUMER_NAME = "saga-orchestrator-v1";

    private final SagaEventStore eventStore;
    private final SagaEventAppender eventAppender;
    private final SagaCommandDispatcher commandDispatcher;
    private final ProcessedMessageDao processedMessageDao;
    private final DeadLetterService deadLetterService;
    private final SagaProperties sagaProperties;
    private final MessagingProperties messagingProperties;
    private final Clock clock;

    public SagaWorkflowService(
            SagaEventStore eventStore,
            SagaEventAppender eventAppender,
            SagaCommandDispatcher commandDispatcher,
            ProcessedMessageDao processedMessageDao,
            DeadLetterService deadLetterService,
            SagaProperties sagaProperties,
            MessagingProperties messagingProperties,
            Clock clock) {
        this.eventStore = eventStore;
        this.eventAppender = eventAppender;
        this.commandDispatcher = commandDispatcher;
        this.processedMessageDao = processedMessageDao;
        this.deadLetterService = deadLetterService;
        this.sagaProperties = sagaProperties;
        this.messagingProperties = messagingProperties;
        this.clock = clock;
    }

    @Transactional
    public boolean handle(ProviderEvent event) {
        if (!processedMessageDao.tryRecord(event.messageId(), CONSUMER_NAME, clock.instant())) {
            return false;
        }
        PayoutSaga saga = eventStore.load(event.sagaId());
        if (!saga.getProvider().equals(event.provider())) {
            throw new InvalidSagaTransitionException("Provider event does not match the saga provider");
        }

        switch (event.eventType()) {
            case FUNDS_RESERVED -> fundsReserved(saga, event);
            case FUNDS_RESERVATION_FAILED -> append(
                    saga,
                    SagaEventType.FUNDS_RESERVATION_FAILED,
                    eventData(event));
            case PAYOUT_SUBMITTED -> payoutSubmitted(saga, event);
            case PAYOUT_SUBMISSION_FAILED -> submissionFailed(saga, event);
            case SETTLEMENT_PENDING -> settlementPending(saga, event);
            case PAYOUT_SETTLED -> append(saga, SagaEventType.PAYOUT_SETTLED, eventData(event));
            case SETTLEMENT_FAILED -> settlementFailed(saga, event);
            case FUNDS_RELEASED -> append(saga, SagaEventType.FUNDS_RELEASED, eventData(event));
            case FUNDS_RELEASE_FAILED -> compensationFailed(saga, event);
            case PROVIDER_UNAVAILABLE -> providerUnavailable(saga, event);
        }
        return true;
    }

    private void fundsReserved(PayoutSaga saga, ProviderEvent event) {
        append(saga, SagaEventType.FUNDS_RESERVED, eventData(event));
        commandDispatcher.dispatch(saga, SagaCommandType.SUBMIT_PAYOUT, 1, Duration.ZERO);
    }

    private void payoutSubmitted(PayoutSaga saga, ProviderEvent event) {
        append(saga, SagaEventType.PAYOUT_SUBMITTED, eventData(event));
        commandDispatcher.dispatch(
                saga,
                SagaCommandType.CHECK_SETTLEMENT,
                1,
                sagaProperties.settlementPollDelay());
    }

    private void submissionFailed(PayoutSaga saga, ProviderEvent event) {
        append(saga, SagaEventType.PAYOUT_SUBMISSION_FAILED, eventData(event));
        beginCompensation(saga, event.data().reason(), event.causationMessageId());
    }

    private void settlementPending(PayoutSaga saga, ProviderEvent event) {
        append(saga, SagaEventType.SETTLEMENT_PENDING, eventData(event));
        if (event.attempt() >= sagaProperties.maxSettlementChecks()) {
            SagaEventData exhausted = SagaEventData.providerResult(
                    event.data().providerReference(),
                    event.attempt(),
                    "Settlement remained pending after the maximum number of checks",
                    event.causationMessageId());
            append(saga, SagaEventType.SETTLEMENT_FAILED, exhausted);
            beginCompensation(saga, exhausted.reason(), event.causationMessageId());
            return;
        }
        commandDispatcher.dispatch(
                saga,
                SagaCommandType.CHECK_SETTLEMENT,
                event.attempt() + 1,
                sagaProperties.settlementPollDelay());
    }

    private void settlementFailed(PayoutSaga saga, ProviderEvent event) {
        append(saga, SagaEventType.SETTLEMENT_FAILED, eventData(event));
        beginCompensation(saga, event.data().reason(), event.causationMessageId());
    }

    private void providerUnavailable(PayoutSaga saga, ProviderEvent event) {
        switch (event.commandType()) {
            case RESERVE_FUNDS -> append(
                    saga,
                    SagaEventType.FUNDS_RESERVATION_FAILED,
                    eventData(event));
            case SUBMIT_PAYOUT -> submissionFailed(saga, event);
            case CHECK_SETTLEMENT -> settlementFailed(saga, event);
            case RELEASE_FUNDS -> compensationFailed(saga, event);
        }
    }

    private void beginCompensation(PayoutSaga saga, String reason, java.util.UUID causationId) {
        append(
                saga,
                SagaEventType.COMPENSATION_REQUESTED,
                SagaEventData.providerResult(saga.getProviderReference(), null, reason, causationId));
        commandDispatcher.dispatch(saga, SagaCommandType.RELEASE_FUNDS, 1, Duration.ZERO);
    }

    private void compensationFailed(PayoutSaga saga, ProviderEvent event) {
        append(saga, SagaEventType.COMPENSATION_FAILED, eventData(event));
        SagaCommand retry = commandDispatcher.create(
                saga,
                SagaCommandType.RELEASE_FUNDS,
                event.attempt() + 1);
        deadLetterService.captureObject(
                messagingProperties.commandTopic(),
                saga.getId().toString(),
                retry,
                "MANUAL_COMPENSATION",
                event.data().reason());
    }

    private void append(PayoutSaga saga, SagaEventType type, SagaEventData data) {
        eventAppender.append(saga, new NewSagaEvent(type, data));
    }

    private SagaEventData eventData(ProviderEvent event) {
        return SagaEventData.providerResult(
                event.data().providerReference(),
                event.attempt(),
                event.data().reason(),
                event.causationMessageId());
    }
}
