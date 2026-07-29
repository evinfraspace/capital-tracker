-- Harden operation import integrity: foreign keys for import linkage.
-- Fails if orphan references already exist (no silent data cleanup).

ALTER TABLE portfolio_operation
    ADD CONSTRAINT fk_portfolio_operation_import_batch
        FOREIGN KEY (import_batch_id)
        REFERENCES operation_import_batch (id);

ALTER TABLE operation_import_item
    ADD CONSTRAINT fk_operation_import_item_created_portfolio_operation
        FOREIGN KEY (created_portfolio_operation_id)
        REFERENCES portfolio_operation (id);
