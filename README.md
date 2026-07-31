# CapitalTracker

Backend MVP и локальный web-интерфейс для учёта инвестиционного портфеля: операции брокерского счёта, рыночные цены и расчёт стоимости/изменения капитала.

## Стек

* Java 21
* Spring Boot 4.0.7
* Maven
* Spring Web (WebMVC)
* Spring Data JPA
* Thymeleaf
* Jakarta Bean Validation
* PostgreSQL 16
* Flyway
* Chart.js 4.4.9 (CDN)
* JUnit 5
* Testcontainers
* Docker Compose

## Архитектура

Модульный монолит с группировкой по функциональности:

```text
account / instrument / operation / operationimport / tinvest / marketprice / portfolio / common / web
```

* REST-контроллеры не содержат финансовых расчётов и продолжают отдавать JSON.
* HTML обслуживают отдельные `@Controller` (пакет `web`); они вызывают application services напрямую, без HTTP к собственному API.
* API отдаёт DTO, не JPA-сущности.
* Транзакции — в сервисах.
* Ошибки REST — `@RestControllerAdvice` (JSON). Ошибки HTML — страницы и сообщения форм.
* Схема БД — только Flyway (`ddl-auto=validate`).

План реализации: [docs/implementation-plan.md](docs/implementation-plan.md).

## Доменные правила

* Покупка/продажа — преобразование cash ↔ актив, не внешний поток.
* Внешние потоки капитала — только `DEPOSIT` и `WITHDRAWAL`.
* Знаки денежного остатка централизованы в `CashFlowRules`.
* Позиция и cash вычисляются из полной истории операций **и опционального opening snapshot**; отрицательные остатки запрещены.
* Opening snapshot — начальное состояние (cash + позиции + `valuationUnitPrice`), не `DEPOSIT`/`BUY`. См. [docs/domain/opening-portfolio-snapshot.md](docs/domain/opening-portfolio-snapshot.md).
* Оценка на дату: операции с `occurredAt` ≤ конец выбранного календарного дня в настроенном часовом поясе (`capital-tracker.time-zone`, по умолчанию `Europe/Helsinki`). На дате начала учёта оценка берётся на `effectiveAt` snapshot.
* `from` / `to` на dashboard и в API — оценка на **конец** начального и конечного дня соответственно (кроме дня tracking start = `effectiveAt`).
* Операции самой даты `from` уже входят в стартовую стоимость и не считаются потоком после начала периода (кроме случая, когда start = opening `effectiveAt`).
* Цена: ровно одна запись на `(instrument_id, price_date)`; при оценке берётся последняя с `priceDate` ≤ даты оценки; иначе ошибка `MISSING_MARKET_PRICE`. На `effectiveAt` для opening-позиций используется `valuationUnitPrice`. После начала учёта для позиций из opening snapshot market price ищется только с `priceDate ≥` даты `effectiveAt` (цены до tracking start не используются). Cash/quantity/price snapshot нормализуются через `MoneyMath` до проверки `> 0`; значения, округляющиеся до нуля, отклоняются доменно.
* Уникальность инструмента: `(ticker, currency)`.
* Идемпотентность импортированных операций: `(account_id, source, external_id)`.
* Cash ведётся **по валютам** (`cashByCurrency`); `baseCurrency` счёта — валюта отчётности, не жёсткий кошелёк. Суммирование валют без FX запрещено.
* Для BUY/SELL/REDEMPTION: `settlementAmount = amount + accruedInterest` (НКД); cash-flow использует settlement. Amount считается из уже нормализованных `quantity`/`unitPrice` (`OperationMonetaryNormalizer`). См. [docs/domain/trade-settlement.md](docs/domain/trade-settlement.md).
* Оценка: `COMPLETE` или `FX_REQUIRED`. Aggregate change/history → `409 FX_CONVERSION_REQUIRED`, если valuation неполна **или** в периоде есть cash-операции не в reporting currency (даже при нулевом иностранном остатке). См. [docs/domain/multicurrency-ledger.md](docs/domain/multicurrency-ledger.md).
* `PositionValueDto.currency` отдаётся в REST value без отдельного instrument lookup.
* Схема: Flyway **V9** (`account_opening_snapshot`, cash/position children, import batch snapshot version). V1–V8 не изменяются.

### Универсальный пакетный импорт

Модуль `operationimport` принимает уже нормализованные операции и не знает форматов API брокеров.

Поток: `NormalizedImportBatch` → preview (сессия + строки, без `PortfolioOperation`) → confirm (повторная валидация под блокировками, атомарное сохранение).

* Один пакет = один `BrokerAccount` + один `source`.
* Дедупликация: `accountId + source + sourceOperationId` (`externalId`).
* Единый порядок timeline (preview, confirm, repository, расчёты портфеля):

  ```text
  occurredAt → sourceOrder (nulls last) → externalId (nulls last) → createdAt → id
  ```

* `sourceOrder` **обязателен** в Generic JSON (`@NotNull`, `@Min(0)`); значение `0` допустимо. Поле **не обязательно уникально**; при одинаковых `occurredAt` и `sourceOrder` окончательный tie-breaker — `sourceOperationId` / `externalId`. Отрицательный `sourceOrder` отклоняется Bean Validation.
* HTML multipart (`POST /imports/preview`) после `ObjectMapper.readValue` прогоняет те же Jakarta Bean Validation правила, что REST (`@Valid` на `ImportPreviewRequest`). Нарушения возвращаются как ошибка файла `INVALID_IMPORT_FILE` на странице `/imports` без HTTP 500 и **без** создания import session / items / portfolio operations.
* Структурно некорректный или пустой JSON-файл тоже отклоняется до application service и не создаёт импортную сессию.
* Ручные операции (HTML `/operations` и `POST /api/operations`) всегда сохраняют `source = MANUAL`. Выбор брокерского источника в форме убран; брокерский `source` в публичном REST отклоняется.
* Public Generic JSON (REST и `/imports`) всегда создаёт `source = GENERIC_JSON`. Источник назначается сервером; на `/imports` нет выбора source. Клиент не может подставить `T_INVESTMENTS` / `SBER_INVESTMENTS` через JSON API или multipart; будущие брокерские адаптеры вызывают application service напрямую со своим источником.
* Список импортов (`GET /api/operation-imports` и страница `/imports`) сортируется стабильно: `createdAt DESC, id DESC`. Ответ — **summary** без `items`, с пагинацией `page`/`size` (default 20, max 100). Подробности со строками — только `GET /api/operation-imports/{batchId}` и UI при открытии сессии.
* FK (миграция V4): `portfolio_operation.import_batch_id` → `operation_import_batch`; `operation_import_item.created_portfolio_operation_id` → `portfolio_operation`.
* `saveAll` используется для единого application-level сохранения; Hibernate JDBC batching (`hibernate.jdbc.batch_size=50`, `order_inserts`/`order_updates`) уменьшает число сетевых round-trips к PostgreSQL. Это не один SQL INSERT на весь пакет.
* Preview и confirm используют один `OperationMonetaryNormalizer`. После успешной preview-нормализации в `OperationImportItem` сохраняются **все** нормализованные поля: `quantity`, `unitPrice`, `amount`, `accruedInterest`, `settlementAmount`, `fee`. Preview response строится из сохранённого item (не из исходного DTO), поэтому accounting-значения с избыточным scale не возвращаются. Для BUY/SELL всегда `amount = MoneyMath.multiplyMoney(quantity, unitPrice)` на сохранённых значениях; preview и confirm монетарно идентичны.
* Дубли не блокируют confirm; сохраняются только `NEW`. Пакет из одних дублей — успешный no-op.
* Лимит размера: `capital-tracker.import.max-batch-size` (по умолчанию 5000).
* Пример JSON: [docs/import/sample-normalized-operations.json](docs/import/sample-normalized-operations.json).
* Документация импорта: [docs/import/README.md](docs/import/README.md).

REST:

```http
POST /api/operation-imports/preview
GET  /api/operation-imports/{batchId}
POST /api/operation-imports/{batchId}/confirm
GET  /api/operation-imports?accountId=&source=&status=&createdFrom=&createdTo=&page=0&size=20
POST /api/operation-imports/{batchId}/cancel
```

Web UI: `/imports` — загрузка `.json` (источник фиксирован: GENERIC_JSON), preview-таблица, подтверждение; список последних 20 сессий из БД без загрузки всех items. Multipart использует ту же Bean Validation, что REST.

### T-Invest read-only discovery

Модуль `tinvest` — исследовательский read-only адаптер к официальному Java SDK (`java-sdk-core` 1.49.3).

* Токен только из `T_INVEST_TOKEN`; не в БД, HTML, REST, логах, `toString`.
* Интеграция выключена по умолчанию (`capital-tracker.t-invest.enabled=false`).
* Discovery сохраняет evidence: operations (отдельные money currencies), trades, instrument snapshots на run; **не** создаёт `PortfolioOperation` / import batch / confirm и **не** вызывает `OperationImportService`. Маппинг discovery → `NormalizedImportBatch` — будущая работа.
* API-вызовы вне DB-транзакции; период `[fromInclusive, toExclusive)`; gateway: `toInclusive = toExclusive − 1ns`.
* Локальные ошибки Instruments API (`INSTRUMENT_NOT_FOUND` / `…_INVALID` / `…_UID_MISSING`) → snapshot `FAILED`, run `COMPLETED`. Фатальные (auth/rate-limit/timeout/unavailable) → run `FAILED` без partial evidence.
* Linking: batch trades, ответ с `updatedRuns[]`; export с raw payload ограничен (`export-max-operations-with-raw`, `export-max-total-raw-bytes`) → HTTP 413.
* Diagnostic JSON через Jackson (structured truncation). Неожиданный RuntimeException → `T_INVEST_DISCOVERY_INTERNAL_ERROR` (500), не `T_INVEST_API_UNAVAILABLE`.
* Live smoke: `.\mvnw.cmd test -Pt-invest-live` (обычный `.\mvnw.cmd clean test` исключает `@Tag("live-t-invest")`).
* Документация: [docs/tinvest/README.md](docs/tinvest/README.md), [operation-mapping.md](docs/tinvest/operation-mapping.md), [stable-id-investigation.md](docs/tinvest/stable-id-investigation.md).

REST:

```http
GET  /api/t-invest/status
GET  /api/t-invest/accounts
POST /api/t-invest/account-links
POST /api/t-invest/instrument-links
POST /api/t-invest/discovery-runs
POST /api/t-invest/discovery-runs/{runId}/import-preview
POST /api/t-invest/market-prices/sync
GET  /api/t-invest/discovery-runs/{runId}
GET  /api/t-invest/discovery-runs/{runId}/operations?includeRawPayload=false
GET  /api/t-invest/discovery-runs/{runId}/operations/{operationId}
GET  /api/t-invest/discovery-runs/{runId}/instruments
GET  /api/t-invest/discovery-runs/{runId}/operation-types
GET  /api/t-invest/discovery-runs/{runId}/export?includeRawPayload=false
```

Web UI: `/t-invest`.

### Часовой пояс

* В БД и доменной модели время операции хранится как UTC `Instant`.
* HTML-форма вводит локальное `datetime-local` в зоне `capital-tracker.time-zone`.
* Конец дня для оценки портфеля считается в той же зоне.
* Переопределение: `CAPITAL_TRACKER_TIME_ZONE` или `capital-tracker.time-zone=Asia/Tokyo` в properties.

### Сумма сделки BUY / SELL

```text
amount = quantity × unitPrice
settlementAmount = amount + accruedInterest   // НКД; по умолчанию accruedInterest = 0
```

* `quantity` и `unitPrice` обязательны и положительны.
* Сервер всегда сохраняет вычисленный `amount` (масштаб денег — 2 знака, `HALF_UP`).
* Поле `amount` во входном DTO для BUY/SELL необязательно; если клиент его передал, оно должно точно совпадать с `quantity × unitPrice`, иначе `400` (`INCONSISTENT_OPERATION_AMOUNT`).
* `accruedInterest` разрешён только для BUY/SELL/REDEMPTION; cash-flow использует `settlementAmount`, не notional в одиночку.
* Комиссия (`fee`) **не** входит в `amount` и учитывается отдельно в cash-flow.

### Комиссия (`fee`)

Разрешена только для: `BUY`, `SELL`, `DIVIDEND`, `COUPON`, `REDEMPTION`.

Для `DEPOSIT`, `WITHDRAWAL`, `FEE`, `TAX` поле `fee` должно отсутствовать или быть `0`. Иначе `400` (`INVALID_OPERATION_FEE`).

Отдельная комиссия брокера:

```text
type = FEE
amount = сумма комиссии
fee = null | 0
```

### Денежный остаток и маржа

Маржинальная торговля в MVP **не поддерживается**. После каждой операции cash счёта не может стать отрицательным:

* нельзя купить (с учётом комиссии) больше, чем есть денег;
* нельзя вывести больше доступного cash;
* нельзя списать `FEE`/`TAX`, если после этого cash &lt; 0.

Нарушение → `409 Conflict` (`INSUFFICIENT_CASH`) с ID счёта, требуемой суммой, доступным остатком и датой операции.

### Проверка временной линии (в т.ч. операции задним числом)

Перед сохранением новой операции (в той же транзакции):

1. Берётся полная история операций счёта.
2. Добавляется создаваемая операция.
3. Список сортируется детерминированно: `occurredAt`, затем `createdAt`, затем `id`.
4. Временная линия воспроизводится с нуля; после каждого шага проверяются cash ≥ 0 и количество каждого инструмента ≥ 0.
5. При нарушении операция отклоняется целиком; частичных записей нет.

Если ломается уже существующая *последующая* операция — `409` (`PORTFOLIO_TIMELINE_VIOLATION`). Если сразу не хватает позиции — `INSUFFICIENT_POSITION`.

Конкурентное создание операций по одному счёту сериализуется пессимистической блокировкой строки `broker_account` (`SELECT … FOR UPDATE`) на время транзакции создания.

### Формулы

```text
value(D) = cash(D) + Σ quantity × marketPrice   // только в валюте отчётности при COMPLETE
```

При ненулевых остатках в других валютах: `valuationStatus = FX_REQUIRED`, `totalValue = null`.

```text
investmentResult = endValue - startValue - deposits + withdrawals
netExternalCashFlow = deposits - withdrawals
residualMarketAndTradingResult =
    investmentResult - dividends - coupons + fees + taxes
```

Период изменения `(from, to]`: операции строго после конца дня `from` и до конца дня `to` включительно
(конец дня — в настроенном `capital-tracker.time-zone`).

### История и базовая линия периода

```text
periodBaseline(date) = startValue + cumulativeDepositsAfterStart(date) - cumulativeWithdrawalsAfterStart(date)
cumulativeInvestmentResult(date) = totalValue(date) - periodBaseline(date)
```

* `cumulativeNetExternalFlow` — сумма внешних потоков **внутри** выбранного периода (после `from`, до точки).
* `periodBaseline` — начальная стоимость плюс эти потоки (капитал без результата периода).
* `cumulativeNetExternalInvested` — совместимое поле REST, равно `cumulativeNetExternalFlow`.

На первой точке: `totalValue = startValue`, `periodBaseline = startValue`, `cumulativeInvestmentResult = 0`.

## Запуск PostgreSQL

```bash
docker compose up -d
```

Параметры по умолчанию (см. `application.properties` / `compose.yaml`):

* URL: `jdbc:postgresql://localhost:5433/capital_tracker`
* user / password: `capital` / `capital`

## Запуск приложения

```bash
.\mvnw.cmd spring-boot:run
```

Приложение слушает `http://localhost:8080`.

Откройте в браузере: [http://localhost:8080/](http://localhost:8080/).

## Web-интерфейс

| Путь | Описание |
|------|----------|
| `/` | Dashboard: выбор счёта, период, показатели, график, позиции, последние операции; ссылка на начало учёта |
| `/accounts` | Список и создание брокерских счетов |
| `/accounts/{id}/opening-snapshot` | Начальный снимок (cash + позиции); динамические строки; не DEPOSIT/BUY |
| `/instruments` | Список и создание инструментов |
| `/operations` | Список и создание операций |
| `/imports` | Пакетный импорт нормализованных операций (GENERIC_JSON) |
| `/market-prices` | Список и создание рыночных цен |

HTML-страницы ошибок: `404`, `409`, `500` (без stack trace).

### Первый сценарий через UI

1. Откройте `/accounts` и создайте счёт (например, `Broker RUB`, брокер `T_INVESTMENTS`, валюта `RUB`).
2. На `/instruments` создайте инструмент (`TEST`, тип `FUND`, валюта `RUB`).
3. На `/operations` добавьте `DEPOSIT` на 100000, затем `BUY` 10 × 1000 по этому инструменту.
4. На `/market-prices` сохраните цену `1100` на нужную дату.
5. На `/` выберите счёт и даты периода, нажмите «Рассчитать».

Ожидаемый результат на конец периода с ценой 1100: стоимость ≈ `101000.00 RUB`, инвестиционный результат ≈ `1000.00 RUB`.

### Как читать график

На dashboard две линии:

1. **Стоимость портфеля** — `totalValue` на каждую точку.
2. **Капитал без результата периода** — `periodBaseline` (`startValue + cumulativeNetExternalFlow`).

Tooltip показывает дату, стоимость, базовый капитал и накопленный инвестиционный результат.
Данные считаются на сервере (`PortfolioService.history` / `evaluatePeriod`); браузер только отображает (Chart.js).

Интервал точек на dashboard выбирается автоматически: `DAY` при периоде ≤ 90 дней, иначе `MONTH`.

### Оптимизации истории

При расчёте периода:

* один раз загружаются операции счёта до конца `to`;
* пакетно загружаются инструменты и рыночные цены;
* точки timeline оцениваются в памяти по заранее подготовленным картам;
* dashboard вызывает `evaluatePeriod` один раз (change + end value + history), без повторных `value`/`change`/`history`.

Ограничения, которые ещё остаются:

* для каждой календарной точки позиции/cash пересчитываются проходом по списку операций (O(dates × operations)), без инкрементального snapshot;
* snapshot-таблицы и внешний кэш не используются;
* список операций UI делает batch-загрузку счетов/инструментов, но не join-проекцию в одном SQL.

### Ограничения истории портфеля

API:

```http
GET /api/portfolio/history?accountId=...&from=YYYY-MM-DD&to=YYYY-MM-DD&interval=DAY|MONTH
```

* `DAY` — не более **366** точек (включительный диапазон дат).
* `MONTH` — не более **120** месяцев; точки: дата `from`, концы месяцев внутри диапазона, дата `to`.
* Слишком большой диапазон → `400` (`HISTORY_RANGE_TOO_LARGE`).
* `to < from` → `400` (`INVALID_PERIOD`).
* Для дат с открытыми позициями нужны рыночные цены (как у `/api/portfolio/value`).

## Запуск тестов

```bash
.\mvnw.cmd clean test
```

Интеграционные тесты поднимают PostgreSQL 16 через Testcontainers (нужен Docker). Локальный `compose.yaml` в тестах не используется.

## HTTP API

| Метод | Путь | Описание |
|-------|------|----------|
| POST | `/api/accounts` | Создать счёт |
| GET | `/api/accounts` | Список счетов |
| GET | `/api/accounts/{id}` | Счёт по id |
| GET | `/api/accounts/{id}/opening-snapshot` | Начальный снимок (`204` если нет) |
| PUT | `/api/accounts/{id}/opening-snapshot` | Создать/заменить снимок |
| DELETE | `/api/accounts/{id}/opening-snapshot` | Удалить снимок (`204`) |
| POST | `/api/instruments` | Создать инструмент |
| GET | `/api/instruments` | Список инструментов |
| GET | `/api/instruments/{id}` | Инструмент по id |
| POST | `/api/operations` | Создать операцию |
| GET | `/api/operations` | Список/фильтр (`accountId`, `type`, `from`, `to`) |
| GET | `/api/operations/{id}` | Операция по id |
| POST | `/api/operation-imports/preview` | Preview нормализованного пакета |
| GET | `/api/operation-imports` | Список импортных сессий |
| GET | `/api/operation-imports/{id}` | Импортная сессия |
| POST | `/api/operation-imports/{id}/confirm` | Подтвердить импорт |
| POST | `/api/operation-imports/{id}/cancel` | Отменить неподтверждённую сессию |
| POST | `/api/market-prices` | Сохранить цену |
| GET | `/api/market-prices` | Список/фильтр |
| GET | `/api/portfolio/value` | Стоимость на дату |
| GET | `/api/portfolio/change` | Изменение между датами |
| GET | `/api/portfolio/history` | История стоимости (`interval=DAY\|MONTH`) |

Ошибки:

```json
{
  "code": "VALIDATION_ERROR",
  "message": "Request validation failed",
  "timestamp": "2024-01-15T12:00:00Z",
  "path": "/api/accounts",
  "fieldErrors": [{"field": "name", "message": "..."}]
}
```

Типичные коды: `400` — форма/противоречивые поля (`INCONSISTENT_OPERATION_AMOUNT`, `INVALID_OPERATION_FEE`, …); `409` — конфликт с состоянием/таймлайном (`INSUFFICIENT_CASH`, `INSUFFICIENT_POSITION`, `PORTFOLIO_TIMELINE_VIOLATION`, `MARKET_PRICE_EXISTS`, …).

## Пример полного сценария (curl)

```bash
# 1. Счёт
curl -s -X POST http://localhost:8080/api/accounts ^
  -H "Content-Type: application/json" ^
  -d "{\"name\":\"Broker RUB\",\"broker\":\"T_INVESTMENTS\",\"baseCurrency\":\"RUB\"}"

# 2. Пополнение 100000 (подставьте ACCOUNT_ID)
curl -s -X POST http://localhost:8080/api/operations ^
  -H "Content-Type: application/json" ^
  -d "{\"accountId\":\"ACCOUNT_ID\",\"occurredAt\":\"2024-01-10T10:00:00Z\",\"type\":\"DEPOSIT\",\"amount\":100000,\"currency\":\"RUB\",\"externalId\":\"dep-1\"}"

# 3. Фонд TEST
curl -s -X POST http://localhost:8080/api/instruments ^
  -H "Content-Type: application/json" ^
  -d "{\"ticker\":\"TEST\",\"name\":\"Test Fund\",\"type\":\"FUND\",\"currency\":\"RUB\"}"

# 4. Покупка 10 x 1000 (amount можно не передавать — сервер вычислит 10000)
curl -s -X POST http://localhost:8080/api/operations ^
  -H "Content-Type: application/json" ^
  -d "{\"accountId\":\"ACCOUNT_ID\",\"instrumentId\":\"INSTRUMENT_ID\",\"occurredAt\":\"2024-01-10T12:00:00Z\",\"type\":\"BUY\",\"quantity\":10,\"unitPrice\":1000,\"fee\":0,\"currency\":\"RUB\",\"externalId\":\"buy-1\"}"

# 5. Цена 1100 на 2024-01-15
curl -s -X POST http://localhost:8080/api/market-prices ^
  -H "Content-Type: application/json" ^
  -d "{\"instrumentId\":\"INSTRUMENT_ID\",\"priceDate\":\"2024-01-15\",\"price\":1100,\"currency\":\"RUB\",\"source\":\"MANUAL\"}"

# 6. Стоимость: cash 90000 + position 11000 = 101000
curl -s "http://localhost:8080/api/portfolio/value?accountId=ACCOUNT_ID&date=2024-01-15"

# 7. Изменение: deposits 100000, investmentResult 1000
curl -s "http://localhost:8080/api/portfolio/change?accountId=ACCOUNT_ID&from=2024-01-01&to=2024-01-15"

# 8. История (дневные точки)
curl -s "http://localhost:8080/api/portfolio/history?accountId=ACCOUNT_ID&from=2024-01-10&to=2024-01-15&interval=DAY"

# Универсальный импорт (подставьте ACCOUNT_ID и INSTRUMENT_ID)
curl -s -X POST http://localhost:8080/api/operation-imports/preview ^
  -H "Content-Type: application/json" ^
  -d "{\"accountId\":\"ACCOUNT_ID\",\"operations\":[{\"sourceOperationId\":\"demo-001\",\"sourceOrder\":1,\"occurredAt\":\"2026-01-01T09:00:00Z\",\"type\":\"DEPOSIT\",\"amount\":100000,\"currency\":\"RUB\"},{\"sourceOperationId\":\"demo-002\",\"sourceOrder\":2,\"occurredAt\":\"2026-01-02T09:00:00Z\",\"type\":\"BUY\",\"instrumentId\":\"INSTRUMENT_ID\",\"quantity\":10,\"unitPrice\":1000,\"fee\":0,\"currency\":\"RUB\"}]}"

curl -s "http://localhost:8080/api/operation-imports?page=0&size=20"
curl -s -X POST http://localhost:8080/api/operation-imports/BATCH_ID/confirm
```

Postman collection: [docs/postman/CapitalTracker-MVP.postman_collection.json](docs/postman/CapitalTracker-MVP.postman_collection.json).

Подробнее про импорт: см. раздел «Универсальный пакетный импорт» выше и [docs/import/sample-normalized-operations.json](docs/import/sample-normalized-operations.json).

## Ограничения MVP

* Мультивалютный cash/ledger есть; **конвертация FX ещё нет** (`FX_REQUIRED` вместо суммарного total).
* Нет пользователей/авторизации.
* T-Invest поддерживает discovery и ручной production-импорт через preview/confirm; нет auto-sync, FX-маппинга и адаптера СберИнвестиций.
* Нет TWR/XIRR, FIFO и налогового учёта по НК РФ.
* Нет маржинальной торговли и коротких позиций (cash ≥ 0, quantity ≥ 0 на всей временной линии).
* Web UI — локальный MVP без сложного дизайна; редактирование/удаление записей не реализовано.
* Нет отката уже подтверждённого импорта; нет редактирования подтверждённых импортных сессий.

## Следующий этап

1. Утверждение stable ID по результатам T-Invest discovery → mapper → `NormalizedImportBatch` → preview → ручной confirm (discovery по-прежнему не вызывает import service).
2. Парсер отчётов СберИнвестиций → `NormalizedImportBatch`.
3. Загрузка дневных котировок.
4. FX-конвертация (курсы) для aggregate value/change/history.
5. Аутентификация и изоляция данных пользователя.
