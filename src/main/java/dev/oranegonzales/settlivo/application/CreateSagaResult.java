package dev.oranegonzales.settlivo.application;

import dev.oranegonzales.settlivo.query.SagaView;

public record CreateSagaResult(
        SagaView saga,
        boolean replayed) {
}
