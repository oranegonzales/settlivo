package dev.oranegonzales.settlivo.domain;

import java.util.UUID;

public class SagaNotFoundException extends RuntimeException {

    public SagaNotFoundException(UUID sagaId) {
        super("No payout saga exists with ID %s".formatted(sagaId));
    }
}
