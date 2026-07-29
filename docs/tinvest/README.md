# T-Invest read-only discovery

Исследовательский адаптер CapitalTracker к [T-Invest API](https://developer.tbank.ru/invest/intro/intro).
На этом этапе **не** создаются `PortfolioOperation`, `OperationImportBatch`, не вызывается `OperationImportService.preview/confirm`,
и **не** создаётся `AccountOpeningSnapshot` из T-Invest (источник `T_INVEST` зарезервирован в схеме).
Discovery остаётся evidence-only; **mapper** discovery → `NormalizedImportBatch` и/или opening snapshot — будущая работа.

## Evidence model (harden)

Discovery сохраняет исследовательские данные, достаточные для анализа mapping и будущего `sourceOperationId`:

| Evidence | Таблица / поля |
|----------|----------------|
| Run | `t_invest_discovery_run` — период `[fromInclusive, toExclusive)`, counters, status, `error_code` / `error_message` |
| Operations | `t_invest_discovered_operation` — type/state/description, отдельные currency для payment/price/commission/accruedInterest, quantity, parent id, trades count, mapping, provisional fingerprint, diagnostic payload |
| Trades | `t_invest_discovered_trade` — каждая сделка отдельно (`source_index`), number/time/quantity/price/currency |
| Instruments | `t_invest_discovered_instrument` — snapshot ответа `GetInstrumentBy` **на конкретный run** + fetch status/error + linked internal id |

Миграции: `V6__harden_tinvest_discovery.sql`, `V7__harden_tinvest_discovery_reliability.sql` (колонка `error_code` у run). V1–V5 не изменяются.

### Почему отдельные trades

Объединённая CSV-строка номеров недостаточна для multi-trade анализа и fingerprint. Порядок сохраняется через `source_index`; одинаковые `tradeNumber` не схлопываются.

### Почему instrument snapshot привязан к run

Ответ API может меняться во времени. Исторический snapshot на run позволяет сравнивать discovery-сессии; глобальная уникальность только по UID запрещена (`UNIQUE (discovery_run_id, instrument_uid)`).

### Local vs fatal instrument errors

**Локальные** (run может стать `COMPLETED`, snapshot UID → `FAILED` / `MISSING_UID`):

* `INSTRUMENT_NOT_FOUND`
* `INSTRUMENT_UID_MISSING`
* `INSTRUMENT_RESPONSE_INVALID`
* `INSTRUMENT_FETCH_FAILED` (нефатальная ошибка конкретного UID)

**Фатальные** (весь run → `FAILED`, partial evidence **не** сохраняется):

* `T_INVEST_AUTHENTICATION_FAILED`
* `T_INVEST_PERMISSION_DENIED`
* `T_INVEST_RATE_LIMITED`
* `T_INVEST_TIMEOUT`
* `T_INVEST_API_UNAVAILABLE`

Классификация — `TInvestDiscoveryErrorClassifier.isFatalForDiscovery` по **структурированному** error code, не по тексту сообщения.

Authentication / rate-limit нельзя прятать как unresolved instrument: иначе сотни UID превратятся в локальные `FAILED` snapshots при истёкшем токене, а evidence операций сохранится частично.

Неожиданный `RuntimeException` (не gateway DomainException) → run `FAILED` с `T_INVEST_DISCOVERY_INTERNAL_ERROR`, REST **500**.  
`T_INVEST_API_UNAVAILABLE` — только внешняя недоступность API, не внутренний баг.

## 1. Read-only token

1. Откройте настройки профиля Т‑Инвестиции.
2. Выпустите токен T‑Invest API с правами **read-only**.
3. Сохраните токен сразу — повторно его посмотреть нельзя.

## 2. Передача `T_INVEST_TOKEN`

```powershell
$env:T_INVEST_TOKEN = "t.your-read-only-token"
$env:CAPITAL_TRACKER_T_INVEST_ENABLED = "true"
```

## 3–4. Токен не в БД; интеграция выключена по умолчанию

Токен не логируется и не возвращается API/HTML. Приложение стартует без токена.

## 5. Запуск discovery

UI: `GET /t-invest`. Период HTML: полуинтервал

```text
fromInclusive = fromDate.atStartOfDay(zone)
toExclusive   = toDate.plusDays(1).atStartOfDay(zone)
```

REST Instant-параметры `from`/`to` имеют ту же семантику `[fromInclusive, toExclusive)`.
Gateway централизованно преобразует `toExclusive` в inclusive `to` API (`toExclusive - 1ns`) через `TInvestOperationsPeriodMapper` — преобразование применяется **один** раз. Тесты mapper покрывают DST spring/autumn и границы дня.

```http
POST /api/t-invest/discovery-runs
```

Требование: `from < to` (отклоняется до API-вызова).

## 6. Cursor pagination

`GetOperationsByCursor`, `limit` ≤ `TInvestGateway.API_MAX_PAGE_LIMIT` (1000). Константа на контракте gateway — application не зависит от `SdkTInvestGateway`.

## 7. Транзакции

API-вызовы (accounts/operations/instruments/retries) выполняются **вне** DB-транзакции.
Короткие TX через `TInvestDiscoveryPersistenceService`:

1. создать run `RUNNING`
2. собрать evidence в памяти
3. сохранить instruments/operations/trades + `COMPLETED`

При фатальной ошибке: отдельная `REQUIRES_NEW` TX → `FAILED` + `error_code` / `error_message`, без partial operation/trade/instrument rows.

## 8. N+1

* Страница операций / export: batch links, snapshots, trades.
* Instrument list: агрегат `GROUP BY instrument_uid` (не загрузка всех ops).
* Unresolved instruments: уникальные UID + batch links/snapshots + aggregate counts.
* **Linking reclassification:** один batch `findAllByDiscoveredOperationIdInOrderByDiscoveredOperationIdAscSourceIndexAsc` — не `findByDiscoveredOperationId` в цикле.

## 9. Linking + reclassification

`POST /api/t-invest/instrument-links` возвращает однозначный результат для всех затронутых runs:

```json
{
  "source": "T_INVESTMENTS",
  "identifierType": "INSTRUMENT_UID",
  "identifierValue": "...",
  "linkedInternalInstrumentId": "...",
  "linkedInternalInstrumentTicker": "...",
  "updatedSnapshots": 2,
  "reclassifiedOperations": 10,
  "updatedRuns": [
    { "runId": "...", "status": "COMPLETED", "mappedOperations": 5, "unsupportedOperations": 0, "unresolvedInstruments": 0, "operationsLoaded": 5 }
  ],
  "requestedRun": null
}
```

`updatedRuns` сортируются `createdAt DESC, id DESC`. Опционально `requestedRunId` в теле запроса заполняет `requestedRun` для UI конкретного run. Linking не вызывает T-Invest API; повтор идемпотентен.

## 10. Diagnostic JSON

Строится Jackson `ObjectMapper` (`TInvestDiagnosticPayloadBuilder`), не конкатенацией строк. При превышении `max-raw-payload-length` формируется **отдельный** сокращённый payload с `truncated=true`, `originalTradeCount`, `includedTradeCount` — всегда валидный JSON. Не участвует в fingerprint / classifier / финансовых расчётах. Токен не включается.

## 11. Export limits

```properties
capital-tracker.t-invest.export-max-operations-with-raw=1000
capital-tracker.t-invest.export-max-total-raw-bytes=5242880
```

Export **без** raw payload — полный evidence.  
При `includeRawPayload=true` превышение лимита → `T_INVEST_EXPORT_LIMIT_EXCEEDED`, HTTP **413**. Часть raw payload незаметно не отбрасывается.

## 12. Live Maven profile

Обычный прогон **не** запускает `@Tag("live-t-invest")`:

```powershell
.\mvnw.cmd clean test
```

Live smoke:

```powershell
.\mvnw.cmd test -Pt-invest-live
```

Требуется `T_INVEST_TOKEN`. Тест read-only; токен не логируется.

## 13. Следующий этап (нужны live fixtures)

1. Реальные multi-trade / child / tax refund / currency mismatch / card / penalty примеры
2. Частота смены `apiOperationId`
3. Утверждение production `sourceOperationId`
4. Mapping → `NormalizedImportBatch` + preview + confirm (отдельный mapper; discovery по-прежнему не вызывает `OperationImportService`)
5. Settlement/НКД и Variant B (standalone FEE) при маппинге — см. `docs/domain/trade-settlement.md`

SDK: `ru.tinkoff.piapi:java-sdk-core:1.49.3`.
