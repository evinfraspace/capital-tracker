# Opening portfolio snapshot

## 1. Зачем нужен opening snapshot

Брокерский счёт часто начинают учитывать **не с нуля**: уже есть деньги и бумаги, а полная история сделок недоступна или не нужна. Opening snapshot фиксирует состояние счёта на дату начала учёта, чтобы последующие продажи, выводы и комиссии можно было проверить без фиктивных `DEPOSIT`/`BUY`.

## 2. Почему это не DEPOSIT и не BUY

`DEPOSIT` и `BUY` — финансовые операции: они увеличивают внешние потоки, появляются в history/change и искажают доходность. Opening snapshot — **отдельное начальное состояние**, а не денежный поток и не сделка.

## 3. Cash balances по валютам

Остатки хранятся по валютам (`RUB`, `CNY`, …). Валюты не суммируются. Нулевые записи не сохраняются.

Сумма сначала нормализуется через `MoneyMath.money` (scale 2, HALF_UP), затем проверяется `normalizedAmount > 0`.
Значения вроде `0.004`, которые после округления становятся `0.00`, отклоняются доменно (`OPENING_SNAPSHOT_CASH_INVALID`) и не доходят до DB CHECK.

## 4. Opening positions

Для каждого инструмента: количество и оценочная цена на `effectiveAt`. Уникальность: один инструмент в snapshot.

`quantity` и `valuationUnitPrice` сначала нормализуются (`MoneyMath.quantity` / `MoneyMath.price`, scale 8), затем проверяются на `> 0`.
Значения, округляющиеся до нуля (например quantity `0.000000001`), отклоняются (`OPENING_SNAPSHOT_POSITION_INVALID`) до обращения к БД.
В entity, timeline, valuation и REST response используются только нормализованные значения.

## 5. Значение `valuationUnitPrice`

Цена позиции **на момент** `effectiveAt` в валюте инструмента:

* используется для начальной оценки портфеля;
* **не** цена покупки и **не** себестоимость;
* **не** участвует в realized P&L / cost basis (cost basis вне scope).

### Нижняя граница market price для opening-позиций

* На `asOf == effectiveAt` → всегда `openingPosition.valuationUnitPrice` (даже если в тот же день есть market price).
* На `asOf > effectiveAt` для позиций из snapshot → последняя market price только в диапазоне
  `openingEffectiveDate ≤ priceDate ≤ valuationDate`.
* Цены **до** начала учёта не используются: они описывают состояние до snapshot, а snapshot уже задаёт более новое состояние на `effectiveAt`.
* Если после `effectiveAt` подходящей market price нет → `MISSING_MARKET_PRICE` (opening price не подменяет отсутствующую более позднюю рыночную цену).
* Позиции, появившиеся после opening (например через BUY), **не** получают opening lower bound и используют обычный поиск `priceDate ≤ valuationDate`.

## 6. Семантика `effectiveAt`

Состояние портфеля **непосредственно на** `effectiveAt` **до** применения последующих операций.

## 7. Почему операции должны быть строго позже

`occurredAt > effectiveAt`. Операция с тем же временем запрещена (`OPERATION_NOT_AFTER_OPENING_SNAPSHOT`), чтобы порядок «снимок → операции» был однозначным.

## 8. Влияние на timeline

`PortfolioTimelineValidator` стартует с opening cash/quantities, затем применяет операции. Opening state **не** превращается в искусственные операции. Проверки `cash ≥ 0` и `qty ≥ 0` сохраняются.

## 9. Влияние на valuation / change / history

* На `effectiveAt`: cash из snapshot; позиции = `qty × valuationUnitPrice`.
* Позже: количества = opening + операции; цена — market price при наличии.
* Change/history только с даты начала учёта; раньше → `PORTFOLIO_BEFORE_TRACKING_START`.
* При `from` = день начала учёта первая точка / startValue отражает opening snapshot.
* Opening **не** увеличивает `deposits` / `withdrawals` / `netExternalFlow`.

## 10. Import preview / confirm

Preview загружает opening state, отклоняет строки с `occurredAt ≤ effectiveAt`, проверяет timeline opening + existing + batch. Confirm блокирует счёт, перечитывает snapshot, повторяет проверки. В batch сохраняются `openingSnapshotId` / `openingSnapshotVersion` с preview; при confirm timeline всегда перепроверяется.

## 11. Почему замена только после полной проверки

`createOrReplace` атомарно: блокировка счёта → валидация запроса → все существующие операции строго после `effectiveAt` → полная timeline с новым state → замена children. При ошибке старый snapshot не меняется.

## 12. Будущее создание из T-Invest

Источник `T_INVEST` зарезервирован. Потребуется mapper портфеля/позиций T-Invest → opening cash/positions + `valuationUnitPrice` на выбранную дату, без автоматического создания в этом этапе.

## 13. Cost basis пока не поддерживается

`valuationUnitPrice` — только оценка. Отдельный cost basis / realized P&L не реализованы.

## 14. UI: произвольное число cash/positions

Страница `/accounts/{id}/opening-snapshot` поддерживает динамическое добавление/удаление строк cash и positions
(`+ Добавить денежный остаток`, `+ Добавить позицию`). Индексы полей перенумеровываются в JS.

* Полностью пустые placeholder-строки отфильтровываются на сервере (MVC).
* Частично заполненные строки получают validation error.
* Backend (`OpeningSnapshotNormalizer` + `AccountOpeningSnapshotService`) — источник истины для validation;
  UI hint и JS не заменяют доменные проверки.
* При validation error введённые строки сохраняются на той же странице; старый snapshot не меняется.
