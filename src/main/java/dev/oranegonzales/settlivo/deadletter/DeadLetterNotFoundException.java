package dev.oranegonzales.settlivo.deadletter;

import java.util.UUID;

public class DeadLetterNotFoundException extends RuntimeException {

    public DeadLetterNotFoundException(UUID id) {
        super("No dead letter exists with ID %s".formatted(id));
    }
}
