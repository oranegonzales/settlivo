CREATE TABLE payouts (
    id UUID PRIMARY KEY,
    account_id UUID NOT NULL,
    amount NUMERIC(20, 2) NOT NULL,
    currency VARCHAR(3) NOT NULL,
    destination_token VARCHAR(128) NOT NULL,
    status VARCHAR(24) NOT NULL,
    version BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT payouts_amount_positive CHECK (amount > 0 AND amount <= 1000000.00),
    CONSTRAINT payouts_currency_format CHECK (currency ~ '^[A-Z]{3}$'),
    CONSTRAINT payouts_destination_is_synthetic CHECK (destination_token ~ '^demo_[A-Za-z0-9_-]+$'),
    CONSTRAINT payouts_status_known CHECK (status IN ('REQUESTED', 'PROCESSING', 'COMPLETED', 'FAILED'))
);

CREATE INDEX payouts_account_created_idx ON payouts (account_id, created_at DESC);
CREATE INDEX payouts_status_created_idx ON payouts (status, created_at);

CREATE TABLE idempotency_records (
    idempotency_key VARCHAR(128) PRIMARY KEY,
    request_hash VARCHAR(64) NOT NULL,
    payout_id UUID NOT NULL UNIQUE REFERENCES payouts (id) ON DELETE RESTRICT,
    created_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT idempotency_key_format CHECK (idempotency_key ~ '^[A-Za-z0-9._:-]{16,128}$'),
    CONSTRAINT idempotency_hash_format CHECK (request_hash ~ '^[0-9a-f]{64}$')
);

CREATE TABLE outbox_events (
    id UUID PRIMARY KEY,
    aggregate_type VARCHAR(64) NOT NULL,
    aggregate_id UUID NOT NULL,
    event_type VARCHAR(128) NOT NULL,
    schema_version INTEGER NOT NULL,
    payload JSONB NOT NULL,
    occurred_at TIMESTAMPTZ NOT NULL,
    status VARCHAR(16) NOT NULL DEFAULT 'PENDING',
    attempts INTEGER NOT NULL DEFAULT 0,
    locked_until TIMESTAMPTZ,
    locked_by VARCHAR(64),
    published_at TIMESTAMPTZ,
    last_error VARCHAR(1000),
    CONSTRAINT outbox_schema_version_positive CHECK (schema_version > 0),
    CONSTRAINT outbox_attempts_nonnegative CHECK (attempts >= 0),
    CONSTRAINT outbox_status_known CHECK (status IN ('PENDING', 'IN_FLIGHT', 'PUBLISHED', 'FAILED')),
    CONSTRAINT outbox_publish_state_consistent CHECK (
        (status = 'PUBLISHED' AND published_at IS NOT NULL)
        OR (status <> 'PUBLISHED' AND published_at IS NULL)
    )
);

CREATE INDEX outbox_events_pending_idx
    ON outbox_events (occurred_at)
    WHERE status IN ('PENDING', 'IN_FLIGHT');

CREATE INDEX outbox_events_aggregate_idx
    ON outbox_events (aggregate_type, aggregate_id, occurred_at);
