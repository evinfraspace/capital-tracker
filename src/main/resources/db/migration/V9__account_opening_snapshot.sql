-- Opening portfolio snapshot: initial cash and positions without synthetic DEPOSIT/BUY

CREATE TABLE account_opening_snapshot (
    id                  UUID            PRIMARY KEY,
    broker_account_id   UUID            NOT NULL REFERENCES broker_account (id),
    effective_at        TIMESTAMPTZ     NOT NULL,
    source              VARCHAR(64)     NOT NULL,
    note                VARCHAR(1024),
    version             BIGINT          NOT NULL DEFAULT 0,
    created_at          TIMESTAMPTZ     NOT NULL,
    updated_at          TIMESTAMPTZ     NOT NULL,
    CONSTRAINT uq_account_opening_snapshot_account UNIQUE (broker_account_id),
    CONSTRAINT ck_account_opening_snapshot_source
        CHECK (source IN ('MANUAL', 'T_INVEST'))
);

CREATE INDEX idx_account_opening_snapshot_account
    ON account_opening_snapshot (broker_account_id);

CREATE TABLE account_opening_cash_balance (
    id                      UUID            PRIMARY KEY,
    opening_snapshot_id     UUID            NOT NULL REFERENCES account_opening_snapshot (id) ON DELETE CASCADE,
    currency                VARCHAR(3)      NOT NULL,
    amount                  NUMERIC(28, 8)  NOT NULL,
    CONSTRAINT uq_opening_cash_snapshot_currency UNIQUE (opening_snapshot_id, currency),
    CONSTRAINT ck_opening_cash_amount_positive CHECK (amount > 0),
    CONSTRAINT ck_opening_cash_currency CHECK (currency ~ '^[A-Z]{3}$')
);

CREATE INDEX idx_opening_cash_snapshot
    ON account_opening_cash_balance (opening_snapshot_id);

CREATE TABLE account_opening_position (
    id                      UUID            PRIMARY KEY,
    opening_snapshot_id     UUID            NOT NULL REFERENCES account_opening_snapshot (id) ON DELETE CASCADE,
    instrument_id           UUID            NOT NULL REFERENCES instrument (id),
    quantity                NUMERIC(28, 8)  NOT NULL,
    valuation_unit_price    NUMERIC(28, 8)  NOT NULL,
    CONSTRAINT uq_opening_position_snapshot_instrument UNIQUE (opening_snapshot_id, instrument_id),
    CONSTRAINT ck_opening_position_quantity_positive CHECK (quantity > 0),
    CONSTRAINT ck_opening_position_valuation_positive CHECK (valuation_unit_price > 0)
);

CREATE INDEX idx_opening_position_snapshot
    ON account_opening_position (opening_snapshot_id);

CREATE INDEX idx_opening_position_instrument
    ON account_opening_position (instrument_id);

ALTER TABLE operation_import_batch
    ADD COLUMN opening_snapshot_id UUID,
    ADD COLUMN opening_snapshot_version BIGINT;
