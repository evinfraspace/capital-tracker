# Trade settlement and accrued interest (НКД)

Bond and other trades settle for more than notional when accrued interest (НКД) is due. CapitalTracker models that explicitly.

## Amount = notional for BUY / SELL

For `BUY` / `SELL`, monetary fields are normalized **before** amount is derived:

```text
quantity' = MoneyMath.quantity(quantity)
unitPrice' = MoneyMath.price(unitPrice)
amount = MoneyMath.multiplyMoney(quantity', unitPrice')   // trade notional
accruedInterest' = MoneyMath.money(accruedInterest or 0)
settlementAmount = amount + accruedInterest'              // BUY/SELL/REDEMPTION
fee' = MoneyMath.money(fee or 0)
```

Invariant after save:

```text
stored amount = moneyRound(stored quantity × stored unitPrice)
stored settlementAmount = stored amount + stored accruedInterest   // trade types
```

* Server always stores values from `OperationMonetaryNormalizer` (shared by manual create, import preview, import confirm).
* Import preview persists the **full** normalization result on `OperationImportItem` (`quantity`, `unitPrice`, `amount`, `accruedInterest`, `settlementAmount`, `fee`). Preview JSON is mapped from that stored item — raw excess-scale inputs are not returned as accounting values.
* Preview and confirm therefore share one monetary result; confirm may re-validate but must not produce a different rounding outcome.
* Client `amount` is optional; if sent, it must match the normalized expected → otherwise `INCONSISTENT_OPERATION_AMOUNT`.
* Fee is **never** part of `amount`.
* Duplicate-fee comparison uses `MoneyMath.money(...)` and `compareTo == 0` on already-normalized parent `fee` and child FEE `amount` (scale must not break equality).

## Accrued interest (НКД)

`accruedInterest` is optional (default `0`) and allowed only for:

* `BUY`
* `SELL`
* `REDEMPTION`

Positive accrued on other types → `OPERATION_ACCRUED_INTEREST_NOT_ALLOWED`.  
Negative accrued → `OPERATION_ACCRUED_INTEREST_INVALID`.

## Settlement amount

```text
settlementAmount = amount + accruedInterest   // BUY / SELL / REDEMPTION
settlementAmount = amount                     // all other types
```

If the client sends `settlementAmount`, it is compared to the value computed from **normalized** quantity, unitPrice, and accruedInterest → otherwise `OPERATION_SETTLEMENT_AMOUNT_INCONSISTENT` (message includes provided, expected, quantity, unitPrice, accruedInterest).

Example (OFZ-style):

```text
quantity = 44, unitPrice = 970.99
amount = 44 × 970.99 = 42723.56
accruedInterest = 1247.84
settlementAmount = 43971.40
fee = 128.17
cash delta (SELL) = +43971.40 − 128.17 = 43843.23
```

UI lists show amount as «Сумма сделки»; expandable settlement details for BUY/SELL/REDEMPTION show НКД (only if > 0), settlement, fee, and cash delta. Cash-only operations do not show a fake НКД row.

## Cash deltas use settlement

`CashFlowRules` uses **settlement**, not notional alone:

| Type | Δ cash (operation currency) |
|------|-----------------------------|
| BUY | `−(settlementAmount + fee)` |
| SELL / REDEMPTION | `+(settlementAmount − fee)` |

Other types still use `amount` (± fee where applicable). Currencies are never netted across buckets.

## One PortfolioOperation per aggregated broker BUY/SELL

Broker APIs (e.g. T-Invest) may return **multiple trades** under one parent operation.

CapitalTracker persists **one** `PortfolioOperation` for the aggregated BUY/SELL:

* quantity / price / notional / accrued / settlement / fee at the parent level;
* multi-trade detail stays in **adapter evidence** (discovery tables), not as multiple portfolio rows.

T-Invest mapper checks:

```text
sum(trade.qty) == parent.qty
money(sum(trade.qty × trade.price)) == money(parent.qty × parent.price)
```

Per-leg price equality with parent price is **not** required (API rounding).

## Adapter verification (future broker import)

Before mapping to `NormalizedImportBatch`, the adapter must verify:

```text
sum(trade.qty) == op.qty
sum(trade.qty × trade.price) + accruedInterest == settlementAmount
```

(Exact money rounding rules belong to the adapter; the domain then re-validates `amount` / `settlementAmount` invariants.)

For T-Invest BUY/SELL payment reconciliation the mapper accepts either:

```text
|payment| == settlement                         // settlement-only (common live payload)
|payment| == settlement ± commission            // cash-inclusive (+ BUY / − SELL)
```

Commission is still imported as **Variant B** child `FEE` (`parent fee = 0`), regardless of which payment shape matched.

## Duplicate fee representation

Two ways to represent commission:

| Variant | Description |
|---------|-------------|
| **A — inline fee** | Parent BUY/SELL has `fee > 0`; no child FEE with the same amount. |
| **B — standalone FEE** | Parent `fee = 0` (or omitted); a child `FEE` row with `parentSourceOperationId` / `parentExternalId`. **Preferred for T-Invest.** |

**Conflict:** parent has inline `fee > 0` **and** a child `FEE` with the **same currency and equal amount** → `DUPLICATE_FEE_REPRESENTATION` (both rows `CONFLICT`). Those rows are not imported; the batch stays confirmable if other `NEW` rows remain (partial confirm).

Parent `fee = 0` + child FEE → valid (Variant B).

## Parent linkage fields

| Field | Where | Meaning |
|-------|--------|---------|
| `parentSourceOperationId` | Import JSON / `NormalizedImportOperation` | Child → parent `sourceOperationId` within the same batch/account+source. |
| `parentExternalId` | `PortfolioOperation` / import item (persisted) | Same linkage after confirm (`externalId` namespace). |

These are **CapitalTracker import ids**, not raw T-Invest `parentOperationId`. Discovery may store the broker parent id in evidence for analysis; the import mapper (future) must map it into `parentSourceOperationId` / `parentExternalId`.

Self-reference (`parentSourceOperationId == sourceOperationId`) → `INVALID_PARENT_REFERENCE`.

## T-Invest import not wired yet

* Read-only **discovery** must **not** call `OperationImportService` (preview/confirm).
* Classifier candidates and settlement/fee rules above guide a **future** mapper.
* Until that mapper exists, multicurrency + settlement are exercised via manual REST/HTML and Generic JSON import.
