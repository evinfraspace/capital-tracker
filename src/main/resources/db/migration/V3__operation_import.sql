-- Universal operation import batches + harden operation uniqueness by source

ALTER TABLE portfolio_operation
    ADD COLUMN source_order INTEGER,
    ADD COLUMN import_batch_id UUID;

ALTER TABLE portfolio_operation
    ADD CONSTRAINT ck_portfolio_operation_source_order_non_negative
        CHECK (source_order IS NULL OR source_order >= 0);

DROP INDEX IF EXISTS uq_portfolio_operation_account_external_id;

CREATE UNIQUE INDEX uq_portfolio_operation_account_source_external_id
    ON portfolio_operation (account_id, source, external_id)
    WHERE external_id IS NOT NULL;

CREATE INDEX idx_portfolio_operation_import_batch
    ON portfolio_operation (import_batch_id);

CREATE TABLE operation_import_batch (
    id                  UUID            PRIMARY KEY,
    account_id          UUID            NOT NULL REFERENCES broker_account (id),
    source              VARCHAR(64)     NOT NULL,
    status              VARCHAR(32)     NOT NULL,
    created_at          TIMESTAMPTZ     NOT NULL,
    confirmed_at        TIMESTAMPTZ,
    total_items         INTEGER         NOT NULL DEFAULT 0,
    new_items           INTEGER         NOT NULL DEFAULT 0,
    duplicate_items     INTEGER         NOT NULL DEFAULT 0,
    invalid_items       INTEGER         NOT NULL DEFAULT 0,
    conflict_items      INTEGER         NOT NULL DEFAULT 0,
    confirmable         BOOLEAN         NOT NULL DEFAULT FALSE,
    error_code          VARCHAR(64),
    error_message       VARCHAR(1024),
    CONSTRAINT ck_operation_import_batch_status
        CHECK (status IN ('PREVIEWED', 'CONFIRMED', 'FAILED', 'CANCELLED')),
    CONSTRAINT ck_operation_import_batch_counts_non_negative
        CHECK (
            total_items >= 0
            AND new_items >= 0
            AND duplicate_items >= 0
            AND invalid_items >= 0
            AND conflict_items >= 0
        )
);

CREATE INDEX idx_operation_import_batch_account_created
    ON operation_import_batch (account_id, created_at DESC);

CREATE INDEX idx_operation_import_batch_source_status_created
    ON operation_import_batch (source, status, created_at DESC);

CREATE TABLE operation_import_item (
    id                              UUID            PRIMARY KEY,
    batch_id                        UUID            NOT NULL REFERENCES operation_import_batch (id) ON DELETE CASCADE,
    row_number                      INTEGER         NOT NULL,
    source_operation_id             VARCHAR(128)    NOT NULL,
    source_order                    INTEGER         NOT NULL,
    occurred_at                     TIMESTAMPTZ     NOT NULL,
    operation_type                  VARCHAR(32)     NOT NULL,
    instrument_id                   UUID,
    quantity                        NUMERIC(28, 8),
    unit_price                      NUMERIC(28, 8),
    amount                          NUMERIC(28, 8),
    fee                             NUMERIC(28, 8),
    currency                        VARCHAR(3),
    raw_payload                     TEXT,
    status                          VARCHAR(32)     NOT NULL,
    error_code                      VARCHAR(64),
    error_message                   VARCHAR(1024),
    created_portfolio_operation_id  UUID,
    CONSTRAINT ck_operation_import_item_status
        CHECK (status IN ('NEW', 'DUPLICATE', 'INVALID', 'CONFLICT', 'IMPORTED')),
    CONSTRAINT ck_operation_import_item_row_number_positive
        CHECK (row_number > 0),
    CONSTRAINT ck_operation_import_item_source_order_non_negative
        CHECK (source_order >= 0),
    CONSTRAINT uq_operation_import_item_batch_row UNIQUE (batch_id, row_number)
);

CREATE INDEX idx_operation_import_item_batch
    ON operation_import_item (batch_id);

CREATE INDEX idx_operation_import_item_batch_source_operation
    ON operation_import_item (batch_id, source_operation_id);
