package dev.oranegonzales.settlivo.idempotency;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "idempotency_records")
public class IdempotencyRecordEntity {

    @Id
    @Column(name = "idempotency_key", nullable = false, length = 128)
    private String key;

    @Column(name = "request_hash", nullable = false, length = 64)
    private String requestHash;

    @Column(name = "payout_id", nullable = false, unique = true)
    private UUID payoutId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected IdempotencyRecordEntity() {
    }

    public IdempotencyRecordEntity(String key, String requestHash, UUID payoutId, Instant createdAt) {
        this.key = key;
        this.requestHash = requestHash;
        this.payoutId = payoutId;
        this.createdAt = createdAt;
    }

    public String getKey() {
        return key;
    }

    public String getRequestHash() {
        return requestHash;
    }

    public UUID getPayoutId() {
        return payoutId;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
