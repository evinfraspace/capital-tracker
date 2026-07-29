# Multicurrency cash ledger

CapitalTracker tracks cash and valuation **per currency**. Cross-currency conversion (FX) is a future stage.

## `baseCurrency` as reporting currency

`BrokerAccount.baseCurrency` is the **reporting currency** for the account (what the UI/API treat as the primary denomination).

It is **not** a hard wallet constraint:

* operations may use any supported `CurrencyCode` (subject to instrument-currency rules for trades);
* a RUB-base account can hold CNY cash from a deposit or coupon;
* surplus in one currency never covers a shortfall in another.

## `cashByCurrency` ledger

Cash is maintained as a map `CurrencyCode → balance`, not a single scalar:

* each operation updates only its own `operation.currency` bucket;
* zero balances are omitted from the map;
* timeline validation (`PortfolioTimelineValidator`) and position cash (`PositionCalculator.cashBalances`) both use this model, optionally seeded from an [opening snapshot](opening-portfolio-snapshot.md).

## Opening snapshot and currency buckets

Opening cash balances and opening positions participate in the bucket of their own currency. A CNY opening balance creates a CNY bucket; RUB+CNY without FX still yields `FX_REQUIRED`. Opening state is not an external flow.

## Currencies cannot be summed without FX

`1000 RUB + 100 CNY` is not a meaningful number without an exchange rate. The domain never nets or adds amounts across currencies.

Consequences:

* portfolio value exposes per-currency **buckets** instead of a silent cross-currency total;
* a single “cash balance” API field reflects only the reporting-currency bucket when other currencies are present;
* use `cashBalances` or `cashBalance(ops, asOf, currency)` — the currency-less overload was removed.

## Valuation status: `COMPLETE` vs `FX_REQUIRED`

`PortfolioValueCalculator` builds `currencyBuckets` (cash + positions market value per currency) and compares them to the reporting currency.

| Status | Meaning |
|--------|---------|
| `COMPLETE` | Every non-zero bucket is in the reporting currency. `totalValue` is cash + positions in that currency. |
| `FX_REQUIRED` | At least one bucket uses another currency. `totalValue` is **`null`**. Scalar `cashBalance` / `positionsMarketValue` still show only the reporting-currency slice. |

`unconvertedCurrencies` lists non-reporting currencies present in buckets (sorted by enum name).

## Currency buckets

Each `CurrencyValueBucket` holds:

* `currency`
* `cashBalance`
* `positionsMarketValue`
* `subtotal` (= cash + positions in that currency only)

Buckets with both cash and positions at zero are omitted. Different buckets must not be summed without FX.

## Aggregate change / history blocked without FX

`GET /api/portfolio/change` and `GET /api/portfolio/history` need a single reporting-currency total.

Two independent checks run before aggregation (`PortfolioFxPolicy`):

1. **Valuation completeness** — every relevant valuation must be `COMPLETE` (`totalValue` non-null).
2. **Period operation currencies** — every cash-affecting operation in the period must use the reporting currency (`CashFlowRules.affectsCash`).

### Why start/end balances are not enough

Foreign operations can fully cancel inside the period:

```text
DEPOSIT 100 CNY
WITHDRAWAL 100 CNY
```

or

```text
COUPON 75.80 CNY
FEE 75.80 CNY
```

Start and end valuations stay `COMPLETE` (CNY balance is zero), but summing those amounts into RUB deposits/coupons/fees would invent false P&L. The policy therefore rejects any foreign cash-affecting operation in the period with **`409 FX_CONVERSION_REQUIRED`** and a deterministic `currencies` list — even when foreign net cash is zero.

### History checks the whole requested period

History does not build a partial chart. If any cash-affecting foreign operation exists anywhere in the requested history period, the entire history/change evaluation fails with the same error. Intra-day CNY that appears and disappears between daily points is still blocked.

`GET /api/portfolio/value` still returns the partial response (`FX_REQUIRED` / buckets / `totalValue: null`) so clients can inspect multicurrency holdings. Dashboard shows the warning «Для общей оценки и графика нужны валютные курсы» and does not plot false points.

## Position DTO currency

`PositionValueDto` includes `currency` so REST clients do not need a separate instrument lookup for market value denomination.

## Deprecated currency-less cashBalance

The overload `cashBalance(ops, asOf)` without an explicit currency was removed. Use `cashBalances` or `cashBalance(ops, asOf, currency)`.

## FX is a future stage

This stage:

* stores and validates multicurrency cash correctly;
* blocks aggregate change/history when foreign ops exist in the period or valuations need FX;
* does **not** load FX rates, convert buckets, or invent a synthetic total.

A later stage will introduce FX rates / conversion so aggregate change and history can complete for multicurrency accounts.
