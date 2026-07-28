# CapitalTracker

Backend MVP для учёта инвестиционного портфеля: операции брокерского счёта, рыночные цены и расчёт стоимости/изменения капитала.

## Стек

* Java 21
* Spring Boot 4.0.7
* Maven
* Spring Web (WebMVC)
* Spring Data JPA
* Jakarta Bean Validation
* PostgreSQL 16
* Flyway
* JUnit 5
* Testcontainers
* Docker Compose

## Архитектура

Модульный монолит с группировкой по функциональности:

```text
account / instrument / operation / marketprice / portfolio / common
```

* REST-контроллеры не содержат финансовых расчётов.
* API отдаёт DTO, не JPA-сущности.
* Транзакции — в сервисах.
* Ошибки — единый `@RestControllerAdvice`.
* Схема БД — только Flyway (`ddl-auto=validate`).

План реализации: [docs/implementation-plan.md](docs/implementation-plan.md).

## Доменные правила

* Покупка/продажа — преобразование cash ↔ актив, не внешний поток.
* Внешние потоки капитала — только `DEPOSIT` и `WITHDRAWAL`.
* Знаки денежного остатка централизованы в `CashFlowRules`.
* Позиция вычисляется из истории операций; отрицательный остаток запрещён.
* Оценка на дату: операции с `occurredAt` ≤ конец дня UTC выбранной даты.
* Цена: последняя доступная с `priceDate` ≤ даты оценки; иначе ошибка `MISSING_MARKET_PRICE`.
* Уникальность инструмента: `(ticker, currency)`.
* Идемпотентность импорта операций: `(account_id, external_id)`.

### Формулы

```text
value(D) = cash(D) + Σ quantity × marketPrice

investmentResult = endValue - startValue - deposits + withdrawals
netExternalCashFlow = deposits - withdrawals
residualMarketAndTradingResult =
    investmentResult - dividends - coupons + fees + taxes
```

Период изменения `(from, to]`: операции строго после конца дня `from` и до конца дня `to` включительно.

## Запуск PostgreSQL

```bash
docker compose up -d
```

Параметры по умолчанию (см. `application.properties` / `compose.yaml`):

* URL: `jdbc:postgresql://localhost:5432/capital_tracker`
* user / password: `capital` / `capital`

## Запуск приложения

```bash
.\mvnw.cmd spring-boot:run
```

Приложение слушает `http://localhost:8080`.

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
| POST | `/api/instruments` | Создать инструмент |
| GET | `/api/instruments` | Список инструментов |
| GET | `/api/instruments/{id}` | Инструмент по id |
| POST | `/api/operations` | Создать операцию |
| GET | `/api/operations` | Список/фильтр (`accountId`, `type`, `from`, `to`) |
| GET | `/api/operations/{id}` | Операция по id |
| POST | `/api/market-prices` | Сохранить цену |
| GET | `/api/market-prices` | Список/фильтр |
| GET | `/api/portfolio/value` | Стоимость на дату |
| GET | `/api/portfolio/change` | Изменение между датами |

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

# 4. Покупка 10 x 1000
curl -s -X POST http://localhost:8080/api/operations ^
  -H "Content-Type: application/json" ^
  -d "{\"accountId\":\"ACCOUNT_ID\",\"instrumentId\":\"INSTRUMENT_ID\",\"occurredAt\":\"2024-01-10T12:00:00Z\",\"type\":\"BUY\",\"quantity\":10,\"unitPrice\":1000,\"amount\":10000,\"fee\":0,\"currency\":\"RUB\",\"externalId\":\"buy-1\"}"

# 5. Цена 1100 на 2024-01-15
curl -s -X POST http://localhost:8080/api/market-prices ^
  -H "Content-Type: application/json" ^
  -d "{\"instrumentId\":\"INSTRUMENT_ID\",\"priceDate\":\"2024-01-15\",\"price\":1100,\"currency\":\"RUB\",\"source\":\"MANUAL\"}"

# 6. Стоимость: cash 90000 + position 11000 = 101000
curl -s "http://localhost:8080/api/portfolio/value?accountId=ACCOUNT_ID&date=2024-01-15"

# 7. Изменение: deposits 100000, investmentResult 1000
curl -s "http://localhost:8080/api/portfolio/change?accountId=ACCOUNT_ID&from=2024-01-01&to=2024-01-15"
```

Postman collection: [docs/postman/CapitalTracker-MVP.postman_collection.json](docs/postman/CapitalTracker-MVP.postman_collection.json).

## Ограничения MVP

* Нет мультивалютной конвертации (расчёты в базовой валюте счёта).
* Нет пользователей/авторизации.
* Нет импорта Т-Инвестиций / СберИнвестиций и автокотировок.
* Нет TWR/XIRR, FIFO и налогового учёта по НК РФ.
* Нет web UI.
* Вставка продажи «в прошлое» не пересчитывает согласованность будущих операций.

## Следующий этап

1. Импорт операций брокера с дедупликацией по `externalId` + `source`.
2. Загрузка дневных котировок.
3. Мультивалютность и валюта оценки.
4. Аутентификация и изоляция данных пользователя.
