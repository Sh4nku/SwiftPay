-- SwiftPay Transaction Gateway — Initial Schema
-- V1__init_schema.sql

CREATE TABLE IF NOT EXISTS accounts (
    user_id     VARCHAR(100) PRIMARY KEY,
    balance     NUMERIC(19, 4)  NOT NULL DEFAULT 0,
    currency    CHAR(3)         NOT NULL DEFAULT 'USD',
    version     BIGINT          NOT NULL DEFAULT 0,
    updated_at  TIMESTAMPTZ     NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS payments (
    id              UUID            PRIMARY KEY DEFAULT gen_random_uuid(),
    transaction_id  VARCHAR(100)    NOT NULL UNIQUE,
    sender_id       VARCHAR(100)    NOT NULL,
    receiver_id     VARCHAR(100)    NOT NULL,
    amount          NUMERIC(19, 4)  NOT NULL,
    currency        CHAR(3)         NOT NULL,
    status          VARCHAR(20)     NOT NULL DEFAULT 'PENDING',
    failure_reason  VARCHAR(500),
    created_at      TIMESTAMPTZ     NOT NULL DEFAULT NOW(),
    updated_at      TIMESTAMPTZ     NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_payments_sender_id     ON payments (sender_id);
CREATE INDEX IF NOT EXISTS idx_payments_receiver_id   ON payments (receiver_id);
CREATE INDEX IF NOT EXISTS idx_payments_status        ON payments (status);
CREATE INDEX IF NOT EXISTS idx_payments_created_at    ON payments (created_at DESC);

-- Seed some test accounts
INSERT INTO accounts (user_id, balance, currency) VALUES
    ('user-001', 100000.0000, 'USD'),
    ('user-002',  50000.0000, 'USD'),
    ('user-003',  75000.0000, 'USD')
ON CONFLICT (user_id) DO NOTHING;
