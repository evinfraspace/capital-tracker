# Operation import

Universal batch import accepts already-normalized operations (`NormalizedImportBatch`) and never knows broker API formats.

## Preview → confirm monetary identity

1. Each row is validated with `OperationValidator` and normalized with `OperationMonetaryNormalizer`.
2. On success, **all** normalized monetary fields are written to `OperationImportItem`:
   `quantity`, `unitPrice`, `amount`, `accruedInterest`, `settlementAmount`, `fee`.
3. Preview response is built from the **persisted** import item (not the raw request DTO).
4. Confirm re-validates under locks and creates `PortfolioOperation` from the same normalizer; values are monetarily identical to preview (`compareTo == 0`).

Excess-scale client inputs (e.g. quantity `0.7973782871`) are **not** returned as accounting values after a successful preview — the stored/returned quantity is `0.79737829`, and `amount = MoneyMath.multiplyMoney(quantity, unitPrice)` holds for BUY/SELL.

Client-provided `settlementAmount` is checked against the settlement computed from **normalized** quantity, unitPrice, and accruedInterest.

Sample payload: [sample-normalized-operations.json](sample-normalized-operations.json).
Domain rules: [../domain/trade-settlement.md](../domain/trade-settlement.md).
