ALTER TABLE market_price
    DROP CONSTRAINT uq_market_price_instrument_date_source;

-- Existing conflicting prices must be resolved explicitly.
-- The migration intentionally fails instead of deleting market data.
ALTER TABLE market_price
    ADD CONSTRAINT uq_market_price_instrument_date
        UNIQUE (instrument_id, price_date);
