-- Harden T-Invest discovery reliability: persist structured run error codes.
-- Does not rewrite existing payloads or delete discovery evidence.

ALTER TABLE t_invest_discovery_run
    ADD COLUMN IF NOT EXISTS error_code VARCHAR(64);

COMMENT ON COLUMN t_invest_discovery_run.error_code IS
    'Structured discovery failure code (e.g. T_INVEST_AUTHENTICATION_FAILED); null when COMPLETED';
