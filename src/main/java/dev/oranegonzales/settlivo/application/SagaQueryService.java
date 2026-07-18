package dev.oranegonzales.settlivo.application;

import dev.oranegonzales.settlivo.domain.SagaNotFoundException;
import dev.oranegonzales.settlivo.domain.SagaStatus;
import dev.oranegonzales.settlivo.domain.StoredSagaEvent;
import dev.oranegonzales.settlivo.eventstore.SagaEventStore;
import dev.oranegonzales.settlivo.query.SagaProjectionDao;
import dev.oranegonzales.settlivo.query.SagaView;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;

@Service
public class SagaQueryService {

    private final SagaProjectionDao projectionDao;
    private final SagaEventStore eventStore;

    public SagaQueryService(SagaProjectionDao projectionDao, SagaEventStore eventStore) {
        this.projectionDao = projectionDao;
        this.eventStore = eventStore;
    }

    public SagaView get(UUID sagaId) {
        return projectionDao.find(sagaId).orElseThrow(() -> new SagaNotFoundException(sagaId));
    }

    public List<SagaView> recent(int limit, SagaStatus status) {
        return projectionDao.findRecent(limit, status);
    }

    public List<StoredSagaEvent> timeline(UUID sagaId) {
        get(sagaId);
        return eventStore.events(sagaId);
    }
}
