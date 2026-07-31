# T-Invest → CapitalTracker operation mapping (candidates)

Классификатор `TInvestOperationClassifier` **только предлагает** соответствие.
Он не создаёт `PortfolioOperation` и не вызывает universal import / `OperationImportService`.
Import preview строится ACL mapper’ом `TInvestOperationMapper` → `NormalizedImportBatch`.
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

| T-Invest type | Suggested | Required fields |
|---------------|-----------|-----------------|
| `OPERATION_TYPE_INPUT` | `DEPOSIT` | payment |
| `OPERATION_TYPE_OUTPUT` | `WITHDRAWAL` | payment |
| `OPERATION_TYPE_BUY` / `BUY_CARD` | `BUY` | UID linked + quantity + payment/price; payment = settlement **или** settlement±commission |
| `OPERATION_TYPE_SELL` / `SELL_CARD` | `SELL` | то же |
| `OPERATION_TYPE_DIVIDEND` | `DIVIDEND` | UID linked + payment |
| `OPERATION_TYPE_COUPON` | `COUPON` | UID linked + payment |
| Ordinary tax debit (`TAX`, `BOND_TAX`, `DIVIDEND_TAX`, progressive variants) | `TAX` | payment |
| Ordinary fee (`BROKER_FEE`, …) **без** `parentOperationId` | `FEE` | payment или commission |
| `OPERATION_TYPE_BOND_REPAYMENT_FULL` | `REDEMPTION` | payment + quantity; иначе review |

### Trades and children

* **Multi-trade:** один `BUY`/`SELL` по агрегатам parent (`quantity` / `price`); legs остаются в discovery evidence. Mapper проверяет `sum(trade.qty) == qty` и money-равенство `sum(qty×price)` parent notional.
* **Child `BROKER_FEE`:** игнорируется в import mapper (комиссия уже уходит в Variant B FEE с parent). Live fixtures: child payment == parent.commission.
* Точное равенство price на каждом trade **не** требуется (округление API).

## Requires review (минимум)

* **`OPERATION_TYPE_OUTPUT_PENALTY`** — penalty; не обычный `WITHDRAWAL`
* **`OPERATION_TYPE_DIV_EXT`** — extended dividend
* Tax refund / tax correction — **не** обычный `TAX` (CapitalTracker `TAX` = денежное списание)
* SWIFT / acquiring / multi cash input-output
* Transfer dividend
* Partial bond repayment
* Securities input/output
* Margin / variation margin
* Futures / options / repo / expiration / delivery
* Несовпадающие валюты payment/price/commission/accruedInterest
* Валюта операции ≠ валюта linked instrument
* `UNRECOGNIZED` / неизвестный enum
* Instrument fetch failed (дополнительно к unresolved, если UID не linked)

## Unsupported

Любой неизвестный тип и `OPERATION_TYPE_OTHER` → `UNSUPPORTED` (не становится `MAPPED_CANDIDATE`).

## Import preview gate

Preview создаётся, если есть хотя бы одна mapped-строка и нет `mappingErrors`.
`requiresReview` / `ignored` (canceled, child fees) **не** блокируют batch — они просто не входят в `NormalizedImportBatch`.

## Reclassification после linking

После явной связи UID → `Instrument`:

1. обновляются все snapshots этого UID (все runs);
2. trades загружаются **одним** batch-запросом по operation IDs;
3. операции переклассифицируются в памяти теми же правилами classifier;
4. counters всех затронутых runs пересчитываются;
5. ответ содержит `updatedRuns[]` (не один случайный run) и опционально `requestedRun`.

Linking не вызывает T-Invest API; повтор с тем же internal instrument идемпотентен.
