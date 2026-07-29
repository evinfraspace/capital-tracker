-- External broker account links, instrument identifiers, T-Invest discovery session

CREATE TABLE broker_external_account_link (
    id                      UUID            PRIMARY KEY,
    source                  VARCHAR(64)     NOT NULL,
    external_account_id     VARCHAR(128)    NOT NULL,
    internal_account_id     UUID            NOT NULL REFERENCES broker_account (id),
    created_at              TIMESTAMPTZ     NOT NULL,
    CONSTRAINT uq_broker_external_account_source_external
        UNIQUE (source, external_account_id)
);

CREATE INDEX idx_broker_external_account_internal
    ON broker_external_account_link (internal_account_id);

CREATE TABLE instrument_external_identifier (
    id                      UUID            PRIMARY KEY,
    instrument_id           UUID            NOT NULL REFERENCES instrument (id),
    source                  VARCHAR(64)     NOT NULL,
    identifier_type         VARCHAR(64)     NOT NULL,
    identifier_value        VARCHAR(256)    NOT NULL,
    created_at              TIMESTAMPTZ     NOT NULL,
    CONSTRAINT ck_instrument_external_identifier_type
        CHECK (identifier_type IN (
            'INSTRUMENT_UID',
            'FIGI',
            'POSITION_UID',
            'TICKER_CLASS_CODE'
        )),
    CONSTRAINT uq_instrument_external_source_type_value
        UNIQUE (source, identifier_type, identifier_value)
);

CREATE INDEX idx_instrument_external_instrument
    ON instrument_external_identifier (instrument_id);

CREATE TABLE t_invest_discovery_run (
    id                          UUID            PRIMARY KEY,
    external_account_id         VARCHAR(128)    NOT NULL,
    internal_account_id         UUID            REFERENCES broker_account (id),
    period_from                 TIMESTAMPTZ     NOT NULL,
    period_to                   TIMESTAMPTZ     NOT NULL,
    status                      VARCHAR(32)     NOT NULL,
    created_at                  TIMESTAMPTZ     NOT NULL,
    completed_at                TIMESTAMPTZ,
    pages_loaded                INTEGER         NOT NULL DEFAULT 0,
    operations_loaded           INTEGER         NOT NULL DEFAULT 0,
    mapped_operations           INTEGER         NOT NULL DEFAULT 0,
    unsupported_operations      INTEGER         NOT NULL DEFAULT 0,
    unresolved_instruments      INTEGER         NOT NULL DEFAULT 0,
    error_message               VARCHAR(2048),
    CONSTRAINT ck_t_invest_discovery_run_status
        CHECK (status IN ('CREATED', 'RUNNING', 'COMPLETED', 'FAILED', 'CANCELLED')),
    CONSTRAINT ck_t_invest_discovery_run_counts_non_negative
        CHECK (
            pages_loaded >= 0
            AND operations_loaded >= 0
            AND mapped_operations >= 0
            AND unsupported_operations >= 0
            AND unresolved_instruments >= 0
        )
);

CREATE INDEX idx_t_invest_discovery_run_created
    ON t_invest_discovery_run (created_at DESC);

CREATE TABLE t_invest_discovered_operation (
    id                              UUID            PRIMARY KEY,
    discovery_run_id                UUID            NOT NULL REFERENCES t_invest_discovery_run (id) ON DELETE CASCADE,
    page_number                     INTEGER         NOT NULL,
    row_number                      INTEGER         NOT NULL,
    cursor_value                    VARCHAR(512),
    api_operation_id                VARCHAR(128),
    parent_operation_id             VARCHAR(128),
    operation_type                  VARCHAR(128)    NOT NULL,
    state                           VARCHAR(64),
    occurred_at                     TIMESTAMPTZ,
    instrument_uid                  VARCHAR(128),
    position_uid                    VARCHAR(128),
    figi                            VARCHAR(64),
    ticker                          VARCHAR(64),
    class_code                      VARCHAR(64),
    payment                         NUMERIC(28, 12),
    price                           NUMERIC(28, 12),
    commission                      NUMERIC(28, 12),
    quantity                        NUMERIC(28, 8),
    quantity_done                   NUMERIC(28, 8),
    currency                        VARCHAR(16),
    trade_numbers                   VARCHAR(2048),
    mapping_status                  VARCHAR(64)     NOT NULL,
    suggested_capital_tracker_type  VARCHAR(32),
    mapping_message                 VARCHAR(1024),
    raw_payload                     TEXT,
    stable_id_candidate             VARCHAR(128),
    stable_id_kind                  VARCHAR(32)     NOT NULL DEFAULT 'PROVISIONAL',
    CONSTRAINT ck_t_invest_discovered_operation_mapping_status
        CHECK (mapping_status IN (
            'MAPPED_CANDIDATE',
            'UNSUPPORTED',
            'REQUIRES_REVIEW',
            'UNRESOLVED_INSTRUMENT',
            'INVALID_DATA'
        )),
    CONSTRAINT ck_t_invest_discovered_operation_stable_id_kind
        CHECK (stable_id_kind IN ('PROVISIONAL')),
    CONSTRAINT ck_t_invest_discovered_operation_page_row_positive
        CHECK (page_number > 0 AND row_number > 0),
    CONSTRAINT uq_t_invest_discovered_operation_run_row
        UNIQUE (discovery_run_id, row_number)
);

CREATE INDEX idx_t_invest_discovered_operation_run
    ON t_invest_discovered_operation (discovery_run_id);

CREATE INDEX idx_t_invest_discovered_operation_run_type
    ON t_invest_discovered_operation (discovery_run_id, operation_type);

CREATE INDEX idx_t_invest_discovered_operation_run_mapping
    ON t_invest_discovered_operation (discovery_run_id, mapping_status);

CREATE INDEX idx_t_invest_discovered_operation_run_instrument
    ON t_invest_discovered_operation (discovery_run_id, instrument_uid);
