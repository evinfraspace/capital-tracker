# Stable ID strategy

## Проблема

Официальный `OperationItem.id` может меняться со временем.
Поэтому на этапе discovery:

* поле сохраняется как `apiOperationId` (диагностика);
* поле API сохраняется как diagnostic evidence и не является `sourceOperationId`;
* discovery сам по себе не вызывает `OperationImportService.preview` / confirm;
* отдельный production mapper использует версионированную форму fingerprint как import ID.

## Provisional fingerprint

REST/UI: `provisionalFingerprint` + `fingerprintKind = PROVISIONAL`  
(колонки БД: `stable_id_candidate` / `stable_id_kind`).

Алгоритм (`TInvestProvisionalFingerprint`) после harden trades:

```text
SHA-256 hex UTF-8 of:
  accountId|operationType|occurredAt|instrumentUid
  |paymentAmount|paymentCurrency|priceAmount|priceCurrency
  |commissionAmount|commissionCurrency
  |accruedInterestAmount|accruedInterestCurrency
  |quantity|quantityDone
  |tradeDetailsSorted
```

Каждая trade detail:

```text
tradeNumber|occurredAt|quantity|price|currency
```

* детали trades сортируются лексикографически (порядок входного массива не влияет);
* `BigDecimal` → `stripTrailingZeros().toPlainString()`;
* **не** включает `apiOperationId`;
* **не** включает diagnostic/raw payload (и изменение raw payload / truncation не меняет fingerprint);
* отсутствие trades допустимо — fingerprint строится по полям операции;
* изменение существенного trade-поля (time/qty/price) меняет fingerprint.

Diagnostic JSON строится отдельно через Jackson (`TInvestDiagnosticPayloadBuilder`) и не участвует в classifier / финансовых расчётах.

В discovery fingerprint продолжает маркироваться как `PROVISIONAL`: evidence не обещает,
что будущие версии API сохранят все входные поля неизменными.

## Production import ID v1

Для импорта из завершённого discovery run выбран следующий контракт:

```text
sourceOperationId = "ti:v1:" + provisionalFingerprint
feeSourceOperationId = parentSourceOperationId + ":fee"
```

Префикс фиксирует версию алгоритма. Реализация не использует нестабильный
`apiOperationId`, raw payload или порядок trades. После production-релиза алгоритм
`v1` нельзя менять на месте: новая стратегия получает `ti:v2:` и отдельную
migration/dedup policy.

## Следующие шаги

1. Продолжать собирать обезличенные live fixtures и отслеживать стабильность `ti:v1`
2. Перед расширением на multi-trade проверить стабильность trade numbers
3. Не менять `ti:v1` без migration/dedup анализа
