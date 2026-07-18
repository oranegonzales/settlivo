package dev.oranegonzales.settlivo.domain;

public class InvalidSagaTransitionException extends RuntimeException {

    public InvalidSagaTransitionException(SagaStatus status, SagaEventType eventType) {
        super("Cannot apply %s while saga is %s".formatted(eventType, status));
    }

    public InvalidSagaTransitionException(String message) {
        super(message);
    }
}
