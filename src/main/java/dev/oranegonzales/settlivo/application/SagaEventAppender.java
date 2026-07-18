package dev.oranegonzales.settlivo.application;

import dev.oranegonzales.settlivo.config.MessagingProperties;
import dev.oranegonzales.settlivo.domain.NewSagaEvent;
import dev.oranegonzales.settlivo.domain.PayoutSaga;
import dev.oranegonzales.settlivo.domain.StoredSagaEvent;
import dev.oranegonzales.settlivo.eventstore.SagaEventStore;
import dev.oranegonzales.settlivo.messaging.OutboxService;
import dev.oranegonzales.settlivo.query.SagaProjectionDao;
import java.time.Clock;
import org.springframework.stereotype.Component;

@Component
public class SagaEventAppender {

    private final SagaEventStore eventStore;
    private final SagaProjectionDao projectionDao;
    private final OutboxService outboxService;
    private final MessagingProperties messagingProperties;
    private final Clock clock;

    public SagaEventAppender(
            SagaEventStore eventStore,
            SagaProjectionDao projectionDao,
            OutboxService outboxService,
            MessagingProperties messagingProperties,
            Clock clock) {
        this.eventStore = eventStore;
        this.projectionDao = projectionDao;
        this.outboxService = outboxService;
        this.messagingProperties = messagingProperties;
        this.clock = clock;
    }

    public StoredSagaEvent append(PayoutSaga saga, NewSagaEvent event) {
        StoredSagaEvent stored = eventStore.append(
                saga.getId(),
                saga.getVersion(),
                event,
                clock.instant());
        saga.apply(stored);
        projectionDao.upsert(saga);
        outboxService.enqueue(
                messagingProperties.lifecycleTopic(),
                saga.getId().toString(),
                event.type().name(),
                stored);
        return stored;
    }
}
