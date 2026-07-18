package dev.oranegonzales.settlivo.deadletter;

import java.util.UUID;

public class DeadLetterAlreadyReplayedException extends RuntimeException {

    public DeadLetterAlreadyReplayedException(UUID id) {
        super("Dead letter %s has already been replayed".formatted(id));
    }
}
