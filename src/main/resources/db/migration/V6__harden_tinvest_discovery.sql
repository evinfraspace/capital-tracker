-- Harden T-Invest discovery evidence: instrument snapshots, trades, richer operation columns.
-- Does not create PortfolioOperation / OperationImportBatch.

CREATE TABLE t_invest_discovered_instrument (
    id                              UUID            PRIMARY KEY,
    discovery_run_id                UUID            NOT NULL REFERENCES t_invest_discovery_run (id) ON DELETE CASCADE,
    instrument_uid                  VARCHAR(128)    NOT NULL,
    position_uid                    VARCHAR(128),
    figi                            VARCHAR(64),
    ticker                          VARCHAR(64),
    class_code                      VARCHAR(64),
    name                            VARCHAR(512),
    instrument_type                 VARCHAR(64),
    currency                        VARCHAR(16),
    lot                             INTEGER,
    trading_status                  VARCHAR(128),
    api_trade_available_flag        BOOLEAN,
    linked_internal_instrument_id   UUID            REFERENCES instrument (id),
    fetch_status                    VARCHAR(32)     NOT NULL,
    fetch_error_code                VARCHAR(64),
    fetch_error_message             VARCHAR(1024),
    created_at                      TIMESTAMPTZ     NOT NULL,
    CONSTRAINT uq_t_invest_discovered_instrument_run_uid
        UNIQUE (discovery_run_id, instrument_uid),
    CONSTRAINT ck_t_invest_discovered_instrument_fetch_status
        CHECK (fetch_status IN ('FETCHED', 'FAILED', 'MISSING_UID', 'NOT_REQUESTED'))
);

CREATE INDEX idx_t_invest_discovered_instrument_run
    ON t_invest_discovered_instrument (discovery_run_id);

CREATE INDEX idx_t_invest_discovered_instrument_run_fetch
    ON t_invest_discovered_instrument (discovery_run_id, fetch_status);

CREATE INDEX idx_t_invest_discovered_instrument_run_ticker
    ON t_invest_discovered_instrument (discovery_run_id, ticker);

CREATE TABLE t_invest_discovered_trade (
    id                          UUID            PRIMARY KEY,
    discovered_operation_id     UUID            NOT NULL REFERENCES t_invest_discovered_operation (id) ON DELETE CASCADE,
    source_index                INTEGER         NOT NULL,
    trade_number                VARCHAR(128),
    occurred_at                 TIMESTAMPTZ,
    quantity                    NUMERIC(28, 8),
    price_amount                NUMERIC(28, 12),
    price_currency              VARCHAR(16),
    created_at                  TIMESTAMPTZ     NOT NULL,
    CONSTRAINT uq_t_invest_discovered_trade_op_index
        UNIQUE (discovered_operation_id, source_index),
    CONSTRAINT ck_t_invest_discovered_trade_source_index_non_negative
        CHECK (source_index >= 0)
);

CREATE INDEX idx_t_invest_discovered_trade_operation
    ON t_invest_discovered_trade (discovered_operation_id);

ALTER TABLE t_invest_discovered_operation
    ADD COLUMN description                  VARCHAR(1024),
    ADD COLUMN payment_currency             VARCHAR(16),
    ADD COLUMN price_currency               VARCHAR(16),
    ADD COLUMN commission_currency          VARCHAR(16),
    ADD COLUMN accrued_interest_amount      NUMERIC(28, 12),
    ADD COLUMN accrued_interest_currency    VARCHAR(16),
    ADD COLUMN trade_count                  INTEGER NOT NULL DEFAULT 0,
    ADD COLUMN child_operation_count        INTEGER NOT NULL DEFAULT 0,
    ADD COLUMN discovered_instrument_id     UUID REFERENCES t_invest_discovered_instrument (id) ON DELETE SET NULL,
    ADD COLUMN api_operation_type_code      INTEGER,
    ADD COLUMN raw_payload_truncated       BOOLEAN NOT NULL DEFAULT FALSE;

CREATE INDEX idx_t_invest_discovered_operation_discovered_instrument
    ON t_invest_discovered_operation (discovered_instrument_id);

ALTER TABLE t_invest_discovered_operation
    ADD CONSTRAINT ck_t_invest_discovered_operation_trade_count_non_negative
        CHECK (trade_count >= 0 AND child_operation_count >= 0);
