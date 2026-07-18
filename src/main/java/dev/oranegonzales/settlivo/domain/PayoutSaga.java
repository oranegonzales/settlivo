package dev.oranegonzales.settlivo.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class PayoutSaga {

    private final UUID id;
    private long version;
    private SagaStatus status;
    private UUID accountId;
    private BigDecimal amount;
    private String currency;
    private String destinationToken;
    private String provider;
    private String providerReference;
    private int settlementChecks;
    private String failureReason;
    private Instant createdAt;
    private Instant updatedAt;

    private PayoutSaga(UUID id) {
        this.id = id;
    }

    public static PayoutSaga rehydrate(UUID sagaId, List<StoredSagaEvent> events) {
        PayoutSaga saga = new PayoutSaga(sagaId);
        events.forEach(saga::apply);
        return saga;
    }

    public void apply(StoredSagaEvent event) {
        if (!id.equals(event.sagaId())) {
            throw new InvalidSagaTransitionException("Event belongs to a different saga");
        }
        if (event.sequenceNumber() != version + 1) {
            throw new InvalidSagaTransitionException(
                    "Expected event sequence %d but received %d".formatted(version + 1, event.sequenceNumber()));
        }

        SagaEventData data = event.data();
        switch (event.type()) {
            case PAYOUT_REQUESTED -> applyRequested(data, event.occurredAt());
            case FUNDS_RESERVED -> {
                requireStatus(event.type(), SagaStatus.REQUESTED);
                status = SagaStatus.FUNDS_RESERVED;
                providerReference = data.providerReference();
            }
            case FUNDS_RESERVATION_FAILED -> {
                requireStatus(event.type(), SagaStatus.REQUESTED);
                status = SagaStatus.FAILED;
                failureReason = data.reason();
            }
            case PAYOUT_SUBMITTED -> {
                requireStatus(event.type(), SagaStatus.FUNDS_RESERVED);
                status = SagaStatus.SUBMITTED;
                providerReference = prefer(data.providerReference(), providerReference);
            }
            case PAYOUT_SUBMISSION_FAILED -> {
                requireStatus(event.type(), SagaStatus.FUNDS_RESERVED);
                status = SagaStatus.SUBMISSION_FAILED;
                failureReason = data.reason();
            }
            case SETTLEMENT_PENDING -> {
                requireStatus(event.type(), SagaStatus.SUBMITTED, SagaStatus.SETTLEMENT_PENDING);
                status = SagaStatus.SETTLEMENT_PENDING;
                settlementChecks = data.attempt() == null ? settlementChecks + 1 : data.attempt();
            }
            case PAYOUT_SETTLED -> {
                requireStatus(event.type(), SagaStatus.SUBMITTED, SagaStatus.SETTLEMENT_PENDING);
                status = SagaStatus.SETTLED;
                settlementChecks = data.attempt() == null ? settlementChecks : data.attempt();
            }
            case SETTLEMENT_FAILED -> {
                requireStatus(event.type(), SagaStatus.SUBMITTED, SagaStatus.SETTLEMENT_PENDING);
                status = SagaStatus.SETTLEMENT_FAILED;
                settlementChecks = data.attempt() == null ? settlementChecks : data.attempt();
                failureReason = data.reason();
            }
            case COMPENSATION_REQUESTED -> {
                requireStatus(
                        event.type(),
                        SagaStatus.FUNDS_RESERVED,
                        SagaStatus.SUBMISSION_FAILED,
                        SagaStatus.SETTLEMENT_FAILED);
                status = SagaStatus.COMPENSATING;
            }
            case FUNDS_RELEASED -> {
                requireStatus(event.type(), SagaStatus.COMPENSATING, SagaStatus.MANUAL_REVIEW);
                status = SagaStatus.COMPENSATED;
            }
            case COMPENSATION_FAILED -> {
                requireStatus(event.type(), SagaStatus.COMPENSATING, SagaStatus.MANUAL_REVIEW);
                status = SagaStatus.MANUAL_REVIEW;
                failureReason = data.reason();
            }
        }

        version = event.sequenceNumber();
        updatedAt = event.occurredAt();
    }

    private void applyRequested(SagaEventData data, Instant occurredAt) {
        if (version != 0) {
            throw new InvalidSagaTransitionException(status, SagaEventType.PAYOUT_REQUESTED);
        }
        status = SagaStatus.REQUESTED;
        accountId = data.accountId();
        amount = data.amount();
        currency = data.currency();
        destinationToken = data.destinationToken();
        provider = data.provider();
        createdAt = occurredAt;
    }

    private void requireStatus(SagaEventType eventType, SagaStatus... allowed) {
        for (SagaStatus candidate : allowed) {
            if (status == candidate) {
                return;
            }
        }
        throw new InvalidSagaTransitionException(status, eventType);
    }

    private String prefer(String candidate, String fallback) {
        return candidate == null || candidate.isBlank() ? fallback : candidate;
    }

    public UUID getId() {
        return id;
    }

    public long getVersion() {
        return version;
    }

    public SagaStatus getStatus() {
        return status;
    }

    public UUID getAccountId() {
        return accountId;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public String getCurrency() {
        return currency;
    }

    public String getDestinationToken() {
        return destinationToken;
    }

    public String getProvider() {
        return provider;
    }

    public String getProviderReference() {
        return providerReference;
    }

    public int getSettlementChecks() {
        return settlementChecks;
    }

    public String getFailureReason() {
        return failureReason;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
