-- Multicurrency cash ledger readiness + bond settlement (НКД) + parent fee linkage.
-- base_currency on broker_account remains reporting currency (not a hard wallet constraint).

ALTER TABLE portfolio_operation
	ADD COLUMN accrued_interest NUMERIC(28, 8) NOT NULL DEFAULT 0,
	ADD COLUMN settlement_amount NUMERIC(28, 8),
	ADD COLUMN parent_external_id VARCHAR(128);

ALTER TABLE operation_import_item
	ADD COLUMN accrued_interest NUMERIC(28, 8) NOT NULL DEFAULT 0,
	ADD COLUMN settlement_amount NUMERIC(28, 8),
	ADD COLUMN parent_external_id VARCHAR(128);

-- Backfill: existing ops have no accrued interest; settlement equals stored amount.
UPDATE portfolio_operation
SET accrued_interest = 0,
	settlement_amount = amount
WHERE settlement_amount IS NULL;

UPDATE operation_import_item
SET accrued_interest = 0,
	settlement_amount = COALESCE(amount, 0)
WHERE settlement_amount IS NULL;

ALTER TABLE portfolio_operation
	ALTER COLUMN settlement_amount SET NOT NULL;

ALTER TABLE operation_import_item
	ALTER COLUMN settlement_amount SET NOT NULL;

ALTER TABLE portfolio_operation
	ADD CONSTRAINT chk_portfolio_operation_accrued_interest_non_negative
		CHECK (accrued_interest >= 0),
	ADD CONSTRAINT chk_portfolio_operation_settlement_amount_non_negative
		CHECK (settlement_amount >= 0);

ALTER TABLE operation_import_item
	ADD CONSTRAINT chk_operation_import_item_accrued_interest_non_negative
		CHECK (accrued_interest >= 0),
	ADD CONSTRAINT chk_operation_import_item_settlement_amount_non_negative
		CHECK (settlement_amount >= 0);
