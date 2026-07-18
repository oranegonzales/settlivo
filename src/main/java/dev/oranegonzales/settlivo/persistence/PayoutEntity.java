package dev.oranegonzales.settlivo.persistence;

import dev.oranegonzales.settlivo.domain.PayoutStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "payouts")
public class PayoutEntity {

    @Id
    private UUID id;

    @Column(name = "account_id", nullable = false)
    private UUID accountId;

    @Column(nullable = false, precision = 20, scale = 2)
    private BigDecimal amount;

    @Column(nullable = false, length = 3)
    private String currency;

    @Column(name = "destination_token", nullable = false, length = 128)
    private String destinationToken;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 24)
    private PayoutStatus status;

    @Version
    @Column(nullable = false)
    private long version;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected PayoutEntity() {
    }

    private PayoutEntity(
            UUID id,
            UUID accountId,
            BigDecimal amount,
            String currency,
            String destinationToken,
            PayoutStatus status,
            Instant createdAt) {
        this.id = id;
        this.accountId = accountId;
        this.amount = amount;
        this.currency = currency;
        this.destinationToken = destinationToken;
        this.status = status;
        this.createdAt = createdAt;
        this.updatedAt = createdAt;
    }

    public static PayoutEntity requested(
            UUID id,
            UUID accountId,
            BigDecimal amount,
            String currency,
            String destinationToken,
            Instant now) {
        return new PayoutEntity(
                id,
                accountId,
                amount,
                currency,
                destinationToken,
                PayoutStatus.REQUESTED,
                now);
    }

    public UUID getId() {
        return id;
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

    public PayoutStatus getStatus() {
        return status;
    }

    public long getVersion() {
        return version;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
