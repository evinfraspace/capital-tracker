# CapitalTracker — план реализации MVP

## 1. Предполагаемая архитектура

Модульный монолит на Spring Boot 4.0.7 / Java 21 с группировкой по функциональности:

| Модуль | Ответственность |
|--------|-----------------|
| `account` | Брокерские счета |
| `instrument` | Ценные бумаги и инструменты |
| `operation` | Портфельные операции + валидация по типу |
| `operationimport` | Универсальный пакетный импорт (preview → confirm) |
| `tinvest` | Read-only discovery T-Invest (без импорта в портфель) |
| `marketprice` | Дневные рыночные цены |
| `portfolio` | Расчёт стоимости и изменения портфеля; проверка временной линии |
| `common` | Валюта, деньги, ошибки API |

Слои внутри модуля: entity → repository → service → controller + DTO.

- REST-контроллеры не содержат финансовых расчётов.
- JPA-сущности не отдаются наружу — только DTO.
- Транзакции в сервисах; чтение — `@Transactional(readOnly = true)`.
- Constructor injection.
- Единый `@RestControllerAdvice`.
- Схема БД только через Flyway; `ddl-auto=validate`, `open-in-view=false`.

## 2. Доменная модель

### BrokerAccount
`id`, `name`, `broker` (`T_INVESTMENTS` | `SBER_INVESTMENTS` | `OTHER`), `baseCurrency`, `createdAt`.

При создании операции строка счёта блокируется (`PESSIMISTIC_WRITE` / `SELECT FOR UPDATE`), чтобы два конфликтующих создания не прошли параллельно.

### Instrument
`id`, `externalId?`, `ticker`, `name`, `type` (`STOCK` | `BOND` | `FUND` | `CURRENCY` | `OTHER`), `currency`.

**Уникальность тикера:** `(ticker, currency)` — один тикер может существовать в разных валютах; глобальная уникальность тикера не требуется.

### PortfolioOperation
`id`, `account`, `instrument?`, `occurredAt` (UTC Instant), `type`, `quantity?`, `unitPrice?`, `amount`,
`accruedInterest`, `settlementAmount`, `fee`, `currency`, `externalId?`, `parentExternalId?`,
`source` (публичное создание всегда `MANUAL`), `createdAt`.

Типы: `DEPOSIT`, `WITHDRAWAL`, `BUY`, `SELL`, `DIVIDEND`, `COUPON`, `FEE`, `TAX`, `REDEMPTION`.

**Смысл `amount`:**
- `BUY` / `SELL`: notional сделки = `quantity × unitPrice` (сервер вычисляет; клиентский `amount` опционален и при наличии должен совпадать).
- Остальные типы: абсолютная денежная величина операции.

**Settlement / НКД:** `accruedInterest` только для BUY/SELL/REDEMPTION; `settlementAmount = amount + accruedInterest`
(для прочих типов = `amount`). Cash-flow использует settlement. См. `docs/domain/trade-settlement.md`.

**`fee`:** только для `BUY`, `SELL`, `DIVIDEND`, `COUPON`, `REDEMPTION`. Для `DEPOSIT` / `WITHDRAWAL` / `FEE` / `TAX` — `null` или `0`.
Inline fee + equal child FEE → `DUPLICATE_FEE_REPRESENTATION` (Variant B / standalone FEE предпочтителен для T-Invest).

**Идемпотентность импорта:** уникальность `(account_id, source, external_id)` при непустом `external_id`.
Для импорта: обязательный `sourceOrder` (≥ 0, может быть 0 и неуникальным) и опциональный `importBatchId`.
`parentSourceOperationId` (JSON) → `parentExternalId` после confirm.

### OperationImportBatch / OperationImportItem
Сессия preview/confirm и строки пакета. Статусы batch: `PREVIEWED` / `CONFIRMED` / `FAILED` / `CANCELLED`.
Статусы строк: `NEW` / `DUPLICATE` / `INVALID` / `CONFLICT` / `IMPORTED`.
`confirmable = newItems > 0` **или** нет `INVALID`/`CONFLICT` (noop confirm для одних дубликатов).
Confirm импортирует только `NEW`; проблемные строки остаются вне портфеля.

После успешной monetary-нормализации preview сохраняет в item полный результат `OperationMonetaryNormalizer`
(`quantity`, `unitPrice`, `amount`, `accruedInterest`, `settlementAmount`, `fee`). Preview response
строится из сохранённого item; confirm повторно валидирует, но не получает другой rounding result.
Для BUY/SELL на сохранённом item: `amount = MoneyMath.multiplyMoney(quantity, unitPrice)`.

Миграции: `V1__init_schema.sql`, `V2__harden_market_price_uniqueness.sql`, `V3__operation_import.sql`,
`V4__harden_operation_import.sql`, `V5__external_broker_identifiers.sql` (T-Invest discovery + external IDs),
`V6__harden_tinvest_discovery.sql` (instrument snapshots, trades, richer operation evidence),
`V7__harden_tinvest_discovery_reliability.sql` (`t_invest_discovery_run.error_code`),
`V8__multicurrency_cash_and_settlement.sql` (accrued/settlement/parent on operations + import items),
`V9__account_opening_snapshot.sql` (opening cash/positions + import batch snapshot version).
V1–V8 не изменяются.

### AccountOpeningSnapshot
Начальное состояние счёта на `effectiveAt`: cash по валютам и позиции с `valuationUnitPrice` (оценка, не cost basis).
Не моделируется как `DEPOSIT`/`BUY`. Один активный snapshot на account. Источник: `MANUAL` (запись);
`T_INVEST` зарезервирован. См. `docs/domain/opening-portfolio-snapshot.md`.

Операции только с `occurredAt > effectiveAt`. Timeline/valuation/import стартуют с opening state.
Удаление запрещено, если история без snapshot невалидна (`OPENING_SNAPSHOT_REQUIRED_BY_EXISTING_HISTORY`).

Денежные поля нормализуются через `OpeningSnapshotNormalizer` (`MoneyMath`) **до** проверки положительности;
значения, округляющиеся до нуля, отклоняются (`OPENING_SNAPSHOT_CASH_INVALID` / `OPENING_SNAPSHOT_POSITION_INVALID`).

Для opening-позиций после `effectiveAt` market price ограничена снизу датой начала учёта; цены до tracking start не используются.
UI `/accounts/{id}/opening-snapshot` поддерживает произвольное число cash/position строк; backend остаётся источником validation.

### MarketPrice
`id`, `instrument`, `priceDate` (LocalDate), `price`, `currency`, `source`.

Уникальность: `(instrument_id, price_date)` — одна итоговая цена на дату; `source` информационный.

## 3. Структура пакетов

```text
com.evinfraspace.CapitalTracker
    ├── CapitalTrackerApplication
    ├── account/
    ├── instrument/
    ├── operation/
    ├── operationimport/
    ├── tinvest/
    ├── marketprice/
    ├── portfolio/
    ├── web/
    └── common/
        └── error/
```

## 4. Последовательность реализации

1. Конфиг, `compose.yaml`, зависимости Testcontainers.
2. Flyway V1 + enums/entities/repositories.
3. CRUD account / instrument / operation / market-price.
4. Ядро: знаки cash-flow, позиции, стоимость, изменение.
5. REST `/api/portfolio/*`.
6. Unit-тесты расчётного ядра.
7. Интеграционные тесты (Testcontainers + PostgreSQL 16).
8. README, Postman, `mvnw clean test`.
9. Усиление инвариантов: сумма BUY/SELL, fee, cash ≥ 0, полная timeline, уникальность цены, доменные исключения.
10. Универсальный импорт операций (`operationimport`): preview/confirm, GENERIC_JSON, UI `/imports`.

## 5. Принятые упрощения

- `baseCurrency` — валюта отчётности; cash/valuation по валютам без FX-конвертации (`FX_REQUIRED`).
- Нет пользователей и авторизации.
- Нет FIFO/налогового учёта по НК РФ.
- Нет TWR/XIRR.
- T-Invest discovery отделён от ручного import preview/confirm через ACL mapper; auto-sync и адаптер СберИнвестиций отсутствуют.
- Цены вводятся вручную через API.
- Оценка на дату: конец календарного дня в настроенной зоне (`capital-tracker.time-zone`, по умолчанию `Europe/Helsinki`).
- Период `(from, to]`: потоки после конца `from` и до конца `to` включительно.
- `periodBaseline = startValue + cumulativeNetExternalFlow`; график сравнивает `totalValue` с `periodBaseline`.
- Нет маржинальной торговли и коротких позиций.

## 6. Основные финансовые правила

### Знаки денежного остатка (централизованы в `CashFlowRules`)

| Тип | Δ cash (в валюте операции) |
|-----|--------|
| DEPOSIT | `+amount` |
| WITHDRAWAL | `-amount` |
| BUY | `-(settlementAmount + fee)` |
| SELL | `+(settlementAmount - fee)` |
| DIVIDEND | `+(amount - fee)` |
| COUPON | `+(amount - fee)` |
| FEE | `-amount` |
| TAX | `-amount` |
| REDEMPTION | `+(settlementAmount - fee)` |

`amount`, `settlementAmount`, `accruedInterest` и `fee` всегда ≥ 0. Валюты не неттятся без FX.

### Позиция

`BUY` → `+qty`; `SELL`/`REDEMPTION` → `-qty`. Отрицательный остаток запрещён.

### Временная линия (`PortfolioTimelineValidator`)

Перед `save` новой операции или пакета: merge + sort
(`occurredAt` → `sourceOrder` nulls last → `externalId` nulls last → `createdAt` → `id`)
+ replay; cash ≥ 0 и qty ≥ 0 после каждого шага. Preview и confirm используют те же поля порядка,
что будут сохранены. `sourceOrder` в Generic JSON обязателен (≥ 0, включая 0) и не обязан быть
уникальным; `sourceOperationId`/`externalId` — окончательный tie-breaker. Отрицательный или
отсутствующий `sourceOrder` отклоняется Bean Validation (REST → `VALIDATION_ERROR`; HTML multipart →
`INVALID_IMPORT_FILE` на `/imports`) **до** создания import session. Multipart после десериализации
JSON через `ObjectMapper` прогоняет те же Jakarta Validation правила, что `@Valid` на REST.
Атрибуция timeline-ошибок
импорта использует тот же `TIMELINE_ORDER`. Проверка и сохранение в одной транзакции.

Generic JSON REST/HTML всегда ставит `GENERIC_JSON` (клиент не подделывает брокерский source;
на `/imports` выбор source убран, источник только серверный).
Ручные операции (HTML/REST) всегда `MANUAL`; брокерские источники — только через внутренний
application service адаптеров.
Список импортов — summary + pagination, порядок `createdAt DESC, id DESC`; details со строками — по `batchId`.
V4 добавляет FK на `import_batch_id` и `created_portfolio_operation_id`.
Hibernate JDBC batching уменьшает round-trips при `saveAll` (не один INSERT на пакет).

Остаётся после discovery-адаптера T-Invest: утверждение stable `sourceOperationId`,
маппинг в `NormalizedImportBatch`, вызов универсального preview и ручной confirm.
Discovery **не** вызывает `OperationImportService`. См. `docs/tinvest/`, `docs/domain/trade-settlement.md`.

### Стоимость на дату

```text
value(D) = reporting cash(D) + Σ reporting-currency quantity × lastPrice
```

Per-currency buckets; при чужих валютах — `FX_REQUIRED`, `totalValue = null`.
Aggregate change/history → `409 FX_CONVERSION_REQUIRED`, если valuation неполна **или** в периоде есть
cash-операции не в reporting currency (нулевой иностранный net balance недостаточен).
См. `docs/domain/multicurrency-ledger.md`. `PositionValueDto` содержит `currency`.
Monetary fields нормализуются до расчёта amount/settlement (`OperationMonetaryNormalizer`).
Import preview хранит полный нормализованный результат; preview ≡ confirm по денежным полям.

Репозиторий цен возвращает одну запись (`findFirst…OrderByPriceDateDesc`), не весь список.
Нет подходящей цены → доменная ошибка (не ноль).

### Изменение портфеля

```text
investmentResult = endValue - startValue - deposits + withdrawals
netExternalCashFlow = deposits - withdrawals
residualMarketAndTradingResult =
    investmentResult - dividends - coupons + fees + taxes
```

`dividends`/`coupons`/`fees`/`taxes` — суммы `amount` соответствующих типов за период (абсолютные величины); `fee` на BUY/SELL/… также входит в `fees`.

Покупка/продажа — преобразование cash ↔ актив, не внешний поток. Внешние потоки — только `DEPOSIT`/`WITHDRAWAL`.

### Округление

Масштаб денег: 2 знака; количества: до 8; цены: до 8. Режим: `HALF_UP`. Централизовано в `MoneyMath`. Промежуточные суммы позиций не округляются скрыто до финального ответа. Для BUY/SELL итог `amount = money(quantity × unitPrice)` — единственное явное округление notional.

### HTTP-коды бизнес-ошибок

| Ситуация | Код | HTTP |
|----------|-----|------|
| Противоречивый amount / недопустимый fee / форма | `INCONSISTENT_OPERATION_AMOUNT`, `INVALID_OPERATION_FEE`, … | 400 |
| Отрицательный cash / позиция / таймлайн | `INSUFFICIENT_CASH` (с валютой), `INSUFFICIENT_POSITION`, `PORTFOLIO_TIMELINE_VIOLATION` | 409 |
| Нужен FX для агрегата | `FX_CONVERSION_REQUIRED` | 409 |
| Дубликат цены на дату | `MARKET_PRICE_EXISTS` | 409 |

## 7. Критерии готовности

- [x] Flyway создаёт схему; Hibernate `validate` проходит.
- [x] CRUD + фильтры операций работают.
- [x] `/api/portfolio/value` и `/change` соответствуют правилам выше.
- [x] Unit-тесты покрывают знаки, позиции, формулу результата.
- [x] Интеграционный сценарий MVP (100k → BUY → цена 1100 → value 101k, result 1k).
- [x] Второй сценарий с комиссией/доходом/выводом.
- [x] Инварианты: amount, fee, cash, timeline, market price uniqueness.
- [x] Универсальный импорт: preview не пишет операции; confirm атомарный и идемпотентный.
- [x] Мультивалютный cash ledger + settlement/НКД (V8); value `COMPLETE`/`FX_REQUIRED`; duplicate-fee protection.
- [x] FX safety для change/history: запрет агрегации при иностранных cash-операциях периода (`PortfolioFxPolicy`); monetary normalization до amount/settlement.
- [x] Opening portfolio snapshot (V9): cash/positions, timeline/valuation/import, REST + UI.
- [ ] FX-конвертация (курсы) для aggregate change/history.
- [ ] T-Invest discovery → `NormalizedImportBatch` mapper (discovery не вызывает import service).
- [ ] T-Invest → `AccountOpeningSnapshot` (источник `T_INVEST` зарезервирован).
- [x] `.\mvnw.cmd clean test` успешен (при доступном Docker).
- [x] README и Postman описывают запуск и сценарий.
