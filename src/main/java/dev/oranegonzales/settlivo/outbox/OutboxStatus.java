package dev.oranegonzales.settlivo.outbox;

public enum OutboxStatus {
    PENDING,
    IN_FLIGHT,
    PUBLISHED,
    FAILED
}
