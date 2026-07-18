package dev.oranegonzales.settlivo.domain;

public enum SagaStatus {
    REQUESTED(false),
    FUNDS_RESERVED(false),
    SUBMITTED(false),
    SETTLEMENT_PENDING(false),
    SUBMISSION_FAILED(false),
    SETTLEMENT_FAILED(false),
    COMPENSATING(false),
    SETTLED(true),
    COMPENSATED(true),
    FAILED(true),
    MANUAL_REVIEW(true);

    private final boolean terminal;

    SagaStatus(boolean terminal) {
        this.terminal = terminal;
    }

    public boolean isTerminal() {
        return terminal;
    }
}
