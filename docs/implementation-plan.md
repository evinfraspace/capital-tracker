# CapitalTracker — план реализации MVP

## 1. Предполагаемая архитектура

Модульный монолит на Spring Boot 4.0.7 / Java 21 с группировкой по функциональности:

| Модуль | Ответственность |
|--------|-----------------|
| `account` | Брокерские счета |
| `instrument` | Ценные бумаги и инструменты |
| `operation` | Портфельные операции + валидация по типу |
| `marketprice` | Дневные рыночные цены |
| `portfolio` | Расчёт стоимости и изменения портфеля |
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

### Instrument
`id`, `externalId?`, `ticker`, `name`, `type` (`STOCK` | `BOND` | `FUND` | `CURRENCY` | `OTHER`), `currency`.

**Уникальность тикера:** `(ticker, currency)` — один тикер может существовать в разных валютах; глобальная уникальность тикера не требуется.

### PortfolioOperation
`id`, `account`, `instrument?`, `occurredAt` (UTC Instant), `type`, `quantity?`, `unitPrice?`, `amount`, `fee`, `currency`, `externalId?`, `source` (по умолчанию `MANUAL`), `createdAt`.

Типы: `DEPOSIT`, `WITHDRAWAL`, `BUY`, `SELL`, `DIVIDEND`, `COUPON`, `FEE`, `TAX`, `REDEMPTION`.

**Идемпотентность импорта:** уникальность `(account_id, external_id)` при непустом `external_id`.

### MarketPrice
`id`, `instrument`, `priceDate` (LocalDate), `price`, `currency`, `source`.

Уникальность: `(instrument_id, price_date, source)`.

## 3. Структура пакетов

```text
com.evinfraspace.CapitalTracker
├── CapitalTrackerApplication
├── account/
├── instrument/
├── operation/
├── marketprice/
├── portfolio/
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

## 5. Принятые упрощения

- Один счёт = одна базовая валюта; мультивалютная конвертация не делается.
- Нет пользователей и авторизации.
- Нет FIFO/налогового учёта по НК РФ.
- Нет TWR/XIRR.
- Нет внешних API брокеров и котировок.
- Цены вводятся вручную через API.
- Оценка на дату: конец календарного дня UTC (`date` 23:59:59.999999999 UTC).
- Период `(from, to]`: потоки после конца `from` и до конца `to` включительно.

## 6. Основные финансовые правила

### Знаки денежного остатка (централизованы в `CashFlowRules`)

| Тип | Δ cash |
|-----|--------|
| DEPOSIT | `+amount` |
| WITHDRAWAL | `-amount` |
| BUY | `-(amount + fee)` |
| SELL | `+(amount - fee)` |
| DIVIDEND | `+(amount - fee)` |
| COUPON | `+(amount - fee)` |
| FEE | `-amount` |
| TAX | `-amount` |
| REDEMPTION | `+(amount - fee)` |

`amount` и `fee` всегда ≥ 0. `fee` у `FEE`/`TAX` обычно 0 (сумма в `amount`).

### Позиция

`BUY` → `+qty`; `SELL`/`REDEMPTION` → `-qty`. Отрицательный остаток запрещён.

### Стоимость на дату

```text
value(D) = cash(D) + Σ quantity(i, D) × lastPrice(i, ≤ D)
```

Нет подходящей цены → доменная ошибка (не ноль).

### Изменение портфеля

```text
investmentResult = endValue - startValue - deposits + withdrawals
netExternalCashFlow = deposits - withdrawals
residualMarketAndTradingResult =
    investmentResult - dividends - coupons + fees + taxes
```

`dividends`/`coupons`/`fees`/`taxes` — суммы `amount` соответствующих типов за период (абсолютные величины).

Покупка/продажа — преобразование cash ↔ актив, не внешний поток. Внешние потоки — только `DEPOSIT`/`WITHDRAWAL`.

### Округление

Масштаб денег: 2 знака; количества: до 8; цены: до 8. Режим: `HALF_UP`. Централизовано в `MoneyMath`. Промежуточные суммы позиций не округляются скрыто до финального ответа.

## 7. Критерии готовности

- [x] Flyway создаёт схему; Hibernate `validate` проходит.
- [x] CRUD + фильтры операций работают.
- [x] `/api/portfolio/value` и `/change` соответствуют правилам выше.
- [x] Unit-тесты покрывают знаки, позиции, формулу результата.
- [x] Интеграционный сценарий MVP (100k → BUY → цена 1100 → value 101k, result 1k).
- [x] Второй сценарий с комиссией/доходом/выводом.
- [x] `.\mvnw.cmd clean test` успешен (при доступном Docker).
- [x] README и Postman описывают запуск и сценарий.
