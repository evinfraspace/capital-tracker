# T-Invest → CapitalTracker operation mapping (candidates)

Классификатор `TInvestOperationClassifier` **только предлагает** соответствие.
Он не создаёт `PortfolioOperation` и не вызывает universal import / `OperationImportService`.
Полноценный mapper (включая settlement/НКД, `parentSourceOperationId`, Variant B FEE) — будущая работа.
Discovery must not call import preview/confirm.

## Mapping status

| Status | Meaning |
|--------|---------|
| `MAPPED_CANDIDATE` | Очевидный кандидат при достаточных полях |
| `UNSUPPORTED` | Незнакомый тип; не сваливается в `OTHER` автоматически |
| `REQUIRES_REVIEW` | Нужен ручной разбор |
| `UNRESOLVED_INSTRUMENT` | Нужен / не связан instrument UID |
| `INVALID_DATA` | Нет типа или отсутствуют обязательные поля |

## Conservative candidates (`MAPPED_CANDIDATE`)

Только очевидные случаи при достаточных данных:

| T-Invest type | Suggested | Required fields |
|---------------|-----------|-----------------|
| `OPERATION_TYPE_INPUT` | `DEPOSIT` | payment |
| `OPERATION_TYPE_OUTPUT` | `WITHDRAWAL` | payment |
| `OPERATION_TYPE_BUY` | `BUY` | UID linked + quantity + payment/price; без children; без currency mismatch; ≤1 trade или review |
| `OPERATION_TYPE_SELL` | `SELL` | то же |
| `OPERATION_TYPE_DIVIDEND` | `DIVIDEND` | UID linked + payment |
| `OPERATION_TYPE_COUPON` | `COUPON` | UID linked + payment |
| Ordinary tax debit (`TAX`, `BOND_TAX`, `DIVIDEND_TAX`, progressive variants) | `TAX` | payment |
| Ordinary fee (`BROKER_FEE`, `SERVICE_FEE`, …; не margin fee) | `FEE` | payment или commission |
| `OPERATION_TYPE_BOND_REPAYMENT_FULL` | `REDEMPTION` | payment + quantity; иначе review |

## Requires review (минимум)

* **`OPERATION_TYPE_BUY_CARD` / `SELL_CARD`** — card operations; до live fixtures не маппятся как обычный BUY/SELL
* **`OPERATION_TYPE_OUTPUT_PENALTY`** — penalty; не обычный `WITHDRAWAL`
* **`OPERATION_TYPE_DIV_EXT`** — extended dividend
* Tax refund / tax correction — **не** обычный `TAX` (CapitalTracker `TAX` = денежное списание)
* SWIFT / acquiring / multi cash input-output
* Transfer dividend
* Partial bond repayment
* Securities input/output
* Margin / variation margin
* Futures / options / repo / expiration / delivery
* Operations with children
* Multiple trades (неоднозначная итоговая сумма)
* Несовпадающие валюты payment/price/commission/accruedInterest
* `UNRECOGNIZED` / неизвестный enum
* Instrument fetch failed (дополнительно к unresolved, если UID не linked)

## Unsupported

Любой неизвестный тип и `OPERATION_TYPE_OTHER` → `UNSUPPORTED` (не становится `MAPPED_CANDIDATE`).

## Reclassification после linking

После явной связи UID → `Instrument`:

1. обновляются все snapshots этого UID (все runs);
2. trades загружаются **одним** batch-запросом по operation IDs;
3. операции переклассифицируются в памяти теми же правилами classifier;
4. counters всех затронутых runs пересчитываются;
5. ответ содержит `updatedRuns[]` (не один случайный run) и опционально `requestedRun`.

Linking не вызывает T-Invest API; повтор с тем же internal instrument идемпотентен.
