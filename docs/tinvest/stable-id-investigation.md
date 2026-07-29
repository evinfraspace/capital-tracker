# Stable ID investigation (provisional)

## Проблема

Официальный `OperationItem.id` может меняться со временем.
Поэтому на этапе discovery:

* поле сохраняется как `apiOperationId` (диагностика);
* **не** является `sourceOperationId` для импорта;
* **не** участвует в unique `(account_id, source, external_id)` портфеля;
* **не** вызывается `OperationImportService.preview` / confirm (и не должен вызываться из discovery до отдельного mapper);
* provisional fingerprint **не** используется для автоматической дедупликации.

## Provisional fingerprint

REST/UI: `provisionalFingerprint` + `fingerprintKind = PROVISIONAL`  
(колонки БД: `stable_id_candidate` / `stable_id_kind`).

Алгоритм (`TInvestProvisionalFingerprint`) после harden trades:

```text
SHA-256 hex UTF-8 of:
  accountId|operationType|occurredAt|instrumentUid
  |paymentAmount|paymentCurrency|quantity|quantityDone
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

Fingerprint остаётся **PROVISIONAL** и не является production ID.

## Следующие шаги

1. Собрать реальные fixtures и частоты смены `apiOperationId`
2. Оценить trade numbers + amount/time как кандидатов для BUY/SELL
3. Утвердить production `sourceOperationId`
4. Подключить `NormalizedImportBatch` + preview
