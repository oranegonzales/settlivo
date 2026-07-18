CREATE TABLE saga_streams (
    saga_id UUID PRIMARY KEY,
    current_version BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT saga_stream_version_nonnegative CHECK (current_version >= 0)
);

CREATE TABLE payout_saga_events (
    event_id UUID PRIMARY KEY,
    saga_id UUID NOT NULL REFERENCES saga_streams (saga_id) ON DELETE RESTRICT,
    sequence_number BIGINT NOT NULL,
    event_type VARCHAR(64) NOT NULL,
    event_data JSONB NOT NULL,
    occurred_at TIMESTAMPTZ NOT NULL,
    UNIQUE (saga_id, sequence_number)
);

CREATE INDEX payout_saga_events_stream_idx
    ON payout_saga_events (saga_id, sequence_number);

CREATE TABLE saga_idempotency (
    idempotency_key VARCHAR(128) PRIMARY KEY,
    request_hash VARCHAR(64) NOT NULL,
    saga_id UUID NOT NULL UNIQUE,
    created_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT saga_idempotency_key_format CHECK (idempotency_key ~ '^[A-Za-z0-9._:-]{16,128}$'),
    CONSTRAINT saga_idempotency_hash_format CHECK (request_hash ~ '^[0-9a-f]{64}$')
);

CREATE TABLE payout_saga_views (
    saga_id UUID PRIMARY KEY,
    status VARCHAR(40) NOT NULL,
    account_id UUID NOT NULL,
    amount NUMERIC(20, 2) NOT NULL,
    currency VARCHAR(3) NOT NULL,
    destination_token VARCHAR(128) NOT NULL,
    provider VARCHAR(48) NOT NULL,
    provider_reference VARCHAR(128),
    version BIGINT NOT NULL,
    settlement_checks INTEGER NOT NULL DEFAULT 0,
    failure_reason VARCHAR(1000),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT saga_view_amount_positive CHECK (amount > 0 AND amount <= 1000000.00),
    CONSTRAINT saga_view_currency_format CHECK (currency ~ '^[A-Z]{3}$'),
    CONSTRAINT saga_view_destination_synthetic CHECK (destination_token ~ '^demo_[A-Za-z0-9_-]+$'),
    CONSTRAINT saga_view_provider_synthetic CHECK (provider ~ '^sandbox-[a-z0-9-]+$'),
    CONSTRAINT saga_view_settlement_checks_nonnegative CHECK (settlement_checks >= 0)
);

CREATE INDEX payout_saga_views_recent_idx
    ON payout_saga_views (created_at DESC);

CREATE INDEX payout_saga_views_status_idx
    ON payout_saga_views (status, updated_at DESC);

CREATE TABLE message_outbox (
    id UUID PRIMARY KEY,
    topic VARCHAR(200) NOT NULL,
    message_key VARCHAR(128) NOT NULL,
    message_type VARCHAR(80) NOT NULL,
    payload JSONB NOT NULL,
    available_at TIMESTAMPTZ NOT NULL,
    status VARCHAR(16) NOT NULL DEFAULT 'PENDING',
    attempts INTEGER NOT NULL DEFAULT 0,
    locked_until TIMESTAMPTZ,
    locked_by VARCHAR(64),
    published_at TIMESTAMPTZ,
    last_error VARCHAR(1000),
    created_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT message_outbox_attempts_nonnegative CHECK (attempts >= 0),
    CONSTRAINT message_outbox_status_known CHECK (status IN ('PENDING', 'IN_FLIGHT', 'PUBLISHED', 'DEAD'))
);

CREATE INDEX message_outbox_ready_idx
    ON message_outbox (available_at, created_at)
    WHERE status IN ('PENDING', 'IN_FLIGHT');

CREATE TABLE processed_messages (
    message_id UUID PRIMARY KEY,
    consumer_name VARCHAR(100) NOT NULL,
    processed_at TIMESTAMPTZ NOT NULL
);

CREATE TABLE provider_chaos_profiles (
    provider VARCHAR(48) PRIMARY KEY,
    mode VARCHAR(32) NOT NULL,
    delay_ms INTEGER NOT NULL DEFAULT 0,
    settlement_pending_checks INTEGER NOT NULL DEFAULT 1,
    updated_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT provider_chaos_provider_synthetic CHECK (provider ~ '^sandbox-[a-z0-9-]+$'),
    CONSTRAINT provider_chaos_delay_range CHECK (delay_ms BETWEEN 0 AND 5000),
    CONSTRAINT provider_chaos_checks_range CHECK (settlement_pending_checks BETWEEN 0 AND 10)
);

CREATE TABLE dead_letters (
    id UUID PRIMARY KEY,
    source_topic VARCHAR(200) NOT NULL,
    message_key VARCHAR(128) NOT NULL,
    payload JSONB NOT NULL,
    category VARCHAR(40) NOT NULL,
    reason VARCHAR(1000) NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'OPEN',
    replay_count INTEGER NOT NULL DEFAULT 0,
    created_at TIMESTAMPTZ NOT NULL,
    replayed_at TIMESTAMPTZ,
    CONSTRAINT dead_letter_status_known CHECK (status IN ('OPEN', 'REPLAYED')),
    CONSTRAINT dead_letter_replay_count_nonnegative CHECK (replay_count >= 0)
);

CREATE INDEX dead_letters_open_idx
    ON dead_letters (created_at DESC)
    WHERE status = 'OPEN';
