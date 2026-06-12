CREATE TABLE partner_accounts (
    partner_id UUID PRIMARY KEY,
    balance NUMERIC(19, 2) NOT NULL DEFAULT 0,
    version BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_balance_non_negative CHECK (balance >= 0)
);

CREATE TABLE transactions (
    id UUID PRIMARY KEY,
    partner_id UUID NOT NULL REFERENCES partner_accounts(partner_id),
    type VARCHAR(20) NOT NULL,
    amount NUMERIC(19, 2) NOT NULL,
    description VARCHAR(500) NOT NULL,
    status VARCHAR(20) NOT NULL,
    idempotency_key VARCHAR(100) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    failure_reason VARCHAR(500),
    CONSTRAINT chk_amount_positive CHECK (amount > 0),
    CONSTRAINT uq_transactions_idempotency UNIQUE (idempotency_key)
);

CREATE TABLE idempotency_records (
    idempotency_key VARCHAR(100) PRIMARY KEY,
    transaction_id UUID NOT NULL REFERENCES transactions(id),
    partner_id UUID NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_transactions_partner_created ON transactions(partner_id, created_at DESC);
CREATE INDEX idx_transactions_status_updated ON transactions(status, updated_at);
