package dev.oranegonzales.settlivo.domain;

public record NewSagaEvent(SagaEventType type, SagaEventData data) {
}
