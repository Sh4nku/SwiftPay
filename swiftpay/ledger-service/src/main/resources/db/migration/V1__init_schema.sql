-- SwiftPay Ledger Service — Initial Schema
-- V1__init_schema.sql

-- Accounts table (shared with Gateway, both services use same DB)
CREATE TABLE IF NOT EXISTS accounts (
    user_id     VARCHAR(100) PRIMARY KEY,
    balance     NUMERIC(19, 4)  NOT NULL DEFAULT 0,
    currency    CHAR(3)         NOT NULL DEFAULT 'USD',
    version     BIGINT          NOT NULL DEFAULT 0,
    updated_at  TIMESTAMPTZ     NOT NULL DEFAULT NOW()
);

-- Immutable ledger entries
CREATE TABLE IF NOT EXISTS ledger_entries (
    id              UUID            PRIMARY KEY DEFAULT gen_random_uuid(),
    transaction_id  VARCHAR(100)    NOT NULL,
    user_id         VARCHAR(100)    NOT NULL REFERENCES accounts(user_id),
    entry_type      VARCHAR(10)     NOT NULL CHECK (entry_type IN ('DEBIT', 'CREDIT')),
    amount          NUMERIC(19, 4)  NOT NULL,
    currency        CHAR(3)         NOT NULL,
    balance_after   NUMERIC(19, 4)  NOT NULL,
    status          VARCHAR(20)     NOT NULL CHECK (status IN ('COMPLETED', 'FAILED')),
    failure_reason  VARCHAR(500),
    created_at      TIMESTAMPTZ     NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_ledger_transaction_id  ON ledger_entries (transaction_id);
CREATE INDEX IF NOT EXISTS idx_ledger_user_id         ON ledger_entries (user_id);
CREATE INDEX IF NOT EXISTS idx_ledger_created_at      ON ledger_entries (created_at DESC);
CREATE INDEX IF NOT EXISTS idx_ledger_status          ON ledger_entries (status);

-- Seed accounts (same as gateway migration — idempotent)
INSERT INTO accounts (user_id, balance, currency) VALUES
    ('user-001', 100000.0000, 'USD'),
    ('user-002',  50000.0000, 'USD'),
    ('user-003',  75000.0000, 'USD')
ON CONFLICT (user_id) DO NOTHING;
