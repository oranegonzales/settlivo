package dev.oranegonzales.settlivo.application;

import dev.oranegonzales.settlivo.api.CreateSagaRequest;
import dev.oranegonzales.settlivo.domain.NewSagaEvent;
import dev.oranegonzales.settlivo.domain.PayoutSaga;
import dev.oranegonzales.settlivo.domain.SagaEventData;
import dev.oranegonzales.settlivo.domain.SagaEventType;
import dev.oranegonzales.settlivo.eventstore.SagaEventStore;
import dev.oranegonzales.settlivo.idempotency.IdempotencyConflictException;
import dev.oranegonzales.settlivo.idempotency.SagaIdempotencyDao;
import dev.oranegonzales.settlivo.idempotency.SagaIdempotencyRecord;
import dev.oranegonzales.settlivo.idempotency.SagaRequestHasher;
import dev.oranegonzales.settlivo.messaging.SagaCommandType;
import dev.oranegonzales.settlivo.query.SagaProjectionDao;
import dev.oranegonzales.settlivo.query.SagaView;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SagaApplicationService {

    private final SagaEventStore eventStore;
    private final SagaEventAppender eventAppender;
    private final SagaCommandDispatcher commandDispatcher;
    private final SagaProjectionDao projectionDao;
    private final SagaIdempotencyDao idempotencyDao;
    private final SagaRequestHasher requestHasher;
    private final Clock clock;

    public SagaApplicationService(
            SagaEventStore eventStore,
            SagaEventAppender eventAppender,
            SagaCommandDispatcher commandDispatcher,
            SagaProjectionDao projectionDao,
            SagaIdempotencyDao idempotencyDao,
            SagaRequestHasher requestHasher,
            Clock clock) {
        this.eventStore = eventStore;
        this.eventAppender = eventAppender;
        this.commandDispatcher = commandDispatcher;
        this.projectionDao = projectionDao;
        this.idempotencyDao = idempotencyDao;
        this.requestHasher = requestHasher;
        this.clock = clock;
    }

    @Transactional
    public CreateSagaResult create(CreateSagaRequest request, String idempotencyKey) {
        CreateSagaRequest normalized = normalize(request);
        String requestHash = requestHasher.hash(normalized);
        UUID sagaId = UUID.randomUUID();
        Instant now = clock.instant();

        if (!idempotencyDao.tryRegister(idempotencyKey, requestHash, sagaId, now)) {
            SagaIdempotencyRecord existing = idempotencyDao.find(idempotencyKey)
                    .orElseThrow(() -> new IllegalStateException("Idempotency registration disappeared"));
            if (!existing.requestHash().equals(requestHash)) {
                throw new IdempotencyConflictException();
            }
            SagaView replayed = projectionDao.find(existing.sagaId())
                    .orElseThrow(() -> new IllegalStateException("Idempotency record has no query projection"));
            return new CreateSagaResult(replayed, true);
        }

        eventStore.createStream(sagaId, now);
        PayoutSaga saga = PayoutSaga.rehydrate(sagaId, List.of());
        eventAppender.append(
                saga,
                new NewSagaEvent(
                        SagaEventType.PAYOUT_REQUESTED,
                        SagaEventData.requested(
                                normalized.accountId(),
                                normalized.amount(),
                                normalized.currency(),
                                normalized.destinationToken(),
                                normalized.provider())));
        commandDispatcher.dispatch(saga, SagaCommandType.RESERVE_FUNDS, 1, Duration.ZERO);
        SagaView view = projectionDao.find(sagaId)
                .orElseThrow(() -> new IllegalStateException("New saga has no query projection"));
        return new CreateSagaResult(view, false);
    }

    private CreateSagaRequest normalize(CreateSagaRequest request) {
        return new CreateSagaRequest(
                request.accountId(),
                request.amount().setScale(2, RoundingMode.UNNECESSARY),
                request.currency(),
                request.destinationToken(),
                request.provider());
    }
}
