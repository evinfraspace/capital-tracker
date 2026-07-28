-- CapitalTracker schema (MVP)

CREATE TABLE broker_account (
    id              UUID            PRIMARY KEY,
    name            VARCHAR(255)    NOT NULL,
    broker          VARCHAR(64)     NOT NULL,
    base_currency   VARCHAR(3)      NOT NULL,
    created_at      TIMESTAMPTZ     NOT NULL,
    CONSTRAINT ck_broker_account_broker
        CHECK (broker IN ('T_INVESTMENTS', 'SBER_INVESTMENTS', 'OTHER')),
    CONSTRAINT ck_broker_account_base_currency
        CHECK (base_currency ~ '^[A-Z]{3}$')
);

CREATE TABLE instrument (
    id              UUID            PRIMARY KEY,
    external_id     VARCHAR(128),
    ticker          VARCHAR(64)     NOT NULL,
    name            VARCHAR(255)    NOT NULL,
    instrument_type VARCHAR(32)     NOT NULL,
    currency        VARCHAR(3)      NOT NULL,
    CONSTRAINT ck_instrument_type
        CHECK (instrument_type IN ('STOCK', 'BOND', 'FUND', 'CURRENCY', 'OTHER')),
    CONSTRAINT ck_instrument_currency
        CHECK (currency ~ '^[A-Z]{3}$'),
    CONSTRAINT uq_instrument_ticker_currency UNIQUE (ticker, currency)
);

CREATE UNIQUE INDEX uq_instrument_external_id
    ON instrument (external_id)
    WHERE external_id IS NOT NULL;

CREATE TABLE portfolio_operation (
    id              UUID            PRIMARY KEY,
    account_id      UUID            NOT NULL REFERENCES broker_account (id),
    instrument_id   UUID            REFERENCES instrument (id),
    occurred_at     TIMESTAMPTZ     NOT NULL,
    operation_type  VARCHAR(32)     NOT NULL,
    quantity        NUMERIC(28, 8),
    unit_price      NUMERIC(28, 8),
    amount          NUMERIC(28, 8)  NOT NULL,
    fee             NUMERIC(28, 8)  NOT NULL DEFAULT 0,
    currency        VARCHAR(3)      NOT NULL,
    external_id     VARCHAR(128),
    source          VARCHAR(64)     NOT NULL DEFAULT 'MANUAL',
    created_at      TIMESTAMPTZ     NOT NULL,
    CONSTRAINT ck_portfolio_operation_type
        CHECK (operation_type IN (
            'DEPOSIT', 'WITHDRAWAL', 'BUY', 'SELL',
            'DIVIDEND', 'COUPON', 'FEE', 'TAX', 'REDEMPTION'
        )),
    CONSTRAINT ck_portfolio_operation_amount_non_negative
        CHECK (amount >= 0),
    CONSTRAINT ck_portfolio_operation_fee_non_negative
        CHECK (fee >= 0),
    CONSTRAINT ck_portfolio_operation_quantity_positive
        CHECK (quantity IS NULL OR quantity > 0),
    CONSTRAINT ck_portfolio_operation_unit_price_positive
        CHECK (unit_price IS NULL OR unit_price > 0),
    CONSTRAINT ck_portfolio_operation_currency
        CHECK (currency ~ '^[A-Z]{3}$')
);

CREATE UNIQUE INDEX uq_portfolio_operation_account_external_id
    ON portfolio_operation (account_id, external_id)
    WHERE external_id IS NOT NULL;

CREATE INDEX idx_portfolio_operation_account_occurred_at
    ON portfolio_operation (account_id, occurred_at);

CREATE INDEX idx_portfolio_operation_account_type_occurred_at
    ON portfolio_operation (account_id, operation_type, occurred_at);

CREATE INDEX idx_portfolio_operation_instrument
    ON portfolio_operation (instrument_id);

CREATE TABLE market_price (
    id              UUID            PRIMARY KEY,
    instrument_id   UUID            NOT NULL REFERENCES instrument (id),
    price_date      DATE            NOT NULL,
    price           NUMERIC(28, 8)  NOT NULL,
    currency        VARCHAR(3)      NOT NULL,
    source          VARCHAR(64)     NOT NULL,
    CONSTRAINT ck_market_price_positive
        CHECK (price > 0),
    CONSTRAINT ck_market_price_currency
        CHECK (currency ~ '^[A-Z]{3}$'),
    CONSTRAINT uq_market_price_instrument_date_source
        UNIQUE (instrument_id, price_date, source)
);

CREATE INDEX idx_market_price_instrument_date
    ON market_price (instrument_id, price_date DESC);
