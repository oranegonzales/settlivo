package dev.oranegonzales.settlivo.domain;

import java.util.UUID;

public class ConcurrentSagaUpdateException extends RuntimeException {

    public ConcurrentSagaUpdateException(UUID sagaId, long expectedVersion) {
        super("Saga %s is no longer at expected version %d".formatted(sagaId, expectedVersion));
    }
}
