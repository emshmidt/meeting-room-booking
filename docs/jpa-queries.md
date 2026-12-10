# Запросы и пагинация в PostgreSQL

Профиль `postgres` выполняет фильтрацию, сортировку и пагинацию коллекций в PostgreSQL. Нумерация страниц начинается с `0`. `size` задаёт максимальное число элементов страницы, а `totalElements` показывает число строк после фильтров до применения `LIMIT` и `OFFSET`. Ответ содержит `items`, `page`, `size`, `totalElements`. Контракт описан в [спецификации API](api-contract.md#формат-страницы).

| Коллекция | Фильтры | Порядок |
|---|---|---|
| `GET /api/v1/rooms` | `capacity >= minCapacity`, если задан порог | `capacity ASC, id ASC` |
| `GET /api/v1/rooms/{roomId}/slots` | Комната, начало в `[from, to)` и, при `availableOnly=true`, доступность | `starts_at ASC, id ASC` |
| `GET /api/v1/bookings` | Текущий `userId`, включая роль `ADMIN`, и необязательный `status` | `created_at DESC, id DESC` |

Методы чтения коллекций работают в транзакции `REPEATABLE READ` с `readOnly = true`. Выборка страницы и подсчёт используют один снимок. Для слотов в этот же снимок входит проверка активных броней. Время `now` берётся из `Clock` один раз на запрос слотов.

## Воспроизведение

Запусти приложение с профилями `postgres,postgres-dev`, настройками подключения из [руководства по PostgreSQL](postgresql-setup.md#проверка-подключения) и `app.demo-user=anna`. Для записи запросов добавь аргумент `--logging.level.org.hibernate.SQL=DEBUG`. Для проверки истории администратора запусти приложение с `app.demo-user=vera` и той же базой.

```bash
BOOKING_API='http://localhost:8080/api/v1'
ORION_ID='00000000-0000-0000-0000-000000000001'
ORION_PERIOD='from=2030-01-14T09:00:00Z&to=2030-01-14T11:00:00Z'
LARGE_PAGE='page=2147483647&size=100'

for page in 0 1 2; do
  curl -i "$BOOKING_API/bookings?page=$page&size=2"
  curl -i "$BOOKING_API/bookings?status=CANCELLED&page=$page&size=2"
done

curl -i "$BOOKING_API/bookings?status=CANCELLED&page=0&size=3"
curl -i "$BOOKING_API/rooms?minCapacity=8&page=0&size=2"
curl -i "$BOOKING_API/rooms?minCapacity=8&page=1&size=2"
curl -i "$BOOKING_API/rooms"
curl -i "$BOOKING_API/rooms?size=101"
curl -i "$BOOKING_API/bookings?status=UNKNOWN"
curl -i "$BOOKING_API/bookings/00000000-0000-0000-0000-000000000001"
curl -i "$BOOKING_API/rooms?minCapacity=8&$LARGE_PAGE"
curl -i "$BOOKING_API/rooms?$LARGE_PAGE"
curl -i "$BOOKING_API/bookings?$LARGE_PAGE"
curl -i "$BOOKING_API/bookings?status=CANCELLED&$LARGE_PAGE"

for available in false true; do
  curl -i "$BOOKING_API/rooms/$ORION_ID/slots?$ORION_PERIOD&availableOnly=$available&page=0&size=100"
  curl -i "$BOOKING_API/rooms/$ORION_ID/slots?$ORION_PERIOD&availableOnly=$available&$LARGE_PAGE"
done

curl -i "$BOOKING_API/rooms/$ORION_ID/slots?$ORION_PERIOD&availableOnly=false&page=1&size=1"
curl -i --get "$BOOKING_API/rooms/$ORION_ID/slots" \
  --data-urlencode 'from=2030-01-14T12:00:00+03:00' \
  --data-urlencode 'to=2030-01-14T14:00:00+03:00' \
  --data-urlencode 'availableOnly=false'
curl -i "$BOOKING_API/rooms/$ORION_ID/slots?from=2030-01-14T12:00:00Z&to=2030-01-14T13:00:00Z"
curl -i "$BOOKING_API/rooms/ffffffff-ffff-ffff-ffff-ffffffffffff/slots?$ORION_PERIOD"
```

## Результаты проверки

Проверено **9 декабря 2026 года** на `booking_app`. В базе было пять комнат, включая `Atlas PostgreSQL`. У Anna было четыре брони, включая отменённую бронь Atlas `20d66a0e-bc2d-433d-8514-7602ea26c2f0`. Ниже её ID сокращён до `20d66a0e…`. ID с окончанием `…0001`–`…0003` относятся к демонстрационным броням Orion. Успешные запросы в следующих двух таблицах вернули `200`.

### История бронирований с `size=2`

| Пользователь | `status` | `page` | `items` в порядке ответа | `totalElements` |
|---|---|---:|---|---:|
| Anna | отсутствует | 0 | `20d66a0e…`, `…0003` | 4 |
| Anna | отсутствует | 1 | `…0002`, `…0001` | 4 |
| Anna | отсутствует | 2 | `[]` | 4 |
| Anna | `CANCELLED` | 0 | `20d66a0e…`, `…0003` | 3 |
| Anna | `CANCELLED` | 1 | `…0002` | 3 |
| Anna | `CANCELLED` | 2 | `[]` | 3 |
| Vera (`ADMIN`) | отсутствует | 0 | `[]` | 0 |

Бронь Atlas идёт первой по `created_at`. Три записи Orion имеют одинаковый `created_at` и упорядочены по `id DESC`.

### Комнаты, слоты и большое смещение

| Параметры запроса | `items` | `totalElements` |
|---|---|---:|
| Комнаты, `minCapacity=8&page=0&size=2` | Vega, Sirius | 3 |
| Слоты Orion, `availableOnly=false&page=0&size=100` | `09:00Z` с `available=false`, `10:00Z` с `available=true` | 2 |
| Слоты Orion, `availableOnly=true&page=0&size=100` | `10:00Z` с `available=true` | 1 |
| Комнаты, `page=2147483647&size=100`, без фильтра / с `minCapacity=8` | `[]` в обоих случаях | 5 / 3 |
| Слоты Orion, `page=2147483647&size=100`, `availableOnly=false` / `true` | `[]` в обоих случаях | 2 / 1 |
| История Anna, `page=2147483647&size=100`, без фильтра / с `CANCELLED` | `[]` в обоих случаях | 4 / 3 |

Смещение `page=2147483647&size=100` равно `214748364700`. Адаптер хранит его как `long` и для значений выше `Integer.MAX_VALUE` сначала выполняет `COUNT` с исходными фильтрами. Если `offset >= totalElements`, возвращается пустая страница с исходными `page` и `size`. В журналах этих запросов зафиксирован подсчёт без запроса строк страницы. Если за смещением есть строки, адаптер использует параметр `OFFSET` в нативном SQL PostgreSQL. Выбор этой ветки и передачу `long` проверили отдельно на подставных значениях `COUNT`.

### Проверка GET и сравнение профилей

Повторная проверка **10 декабря 2026 года** подтвердила выдачу истории из таблицы выше. В рабочем наборе итог Anna равен `4` без `status` и `3` при `CANCELLED`, а история Vera остаётся пустой.

| Запрос | HTTP | Фактический результат |
|---|---:|---|
| `GET /api/v1/rooms?minCapacity=8&page=0&size=2` | 200 | Vega → Sirius, `totalElements=3`. В профилях `postgres` и `memory` совпали все поля JSON. |
| `GET /api/v1/rooms?minCapacity=8&page=1&size=2` | 200 | Luna, `totalElements=3`. |
| `GET /api/v1/rooms` | 200 | Orion → Atlas PostgreSQL → Vega → Sirius → Luna, `page=0`, `size=20`, `totalElements=5` в `postgres`. |
| Слоты Orion за `[09:00Z, 11:00Z)`, `availableOnly=false` | 200 | `09:00Z` с `available=false`, `10:00Z` с `available=true`, итог `2`. При записи границ как `12:00+03:00` и `14:00+03:00` тело ответа совпало. |
| Слоты Orion за тот же период, `availableOnly=true` | 200 | Только `10:00Z` с `available=true`, итог `1`. |
| Слоты Orion за тот же период, `availableOnly=false&page=1&size=1` | 200 | `10:00Z` с `available=true`, `totalElements=2`. |
| Слоты Orion за `[12:00Z, 13:00Z)` 14 января 2030 года | 200 | `items=[]`, `page=0`, `size=20`, `totalElements=0`. |
| Слоты комнаты `ffffffff-ffff-ffff-ffff-ffffffffffff` с корректным периодом | 404 | `ROOM_NOT_FOUND`, `fieldErrors=[]`. |
| `GET /api/v1/rooms?size=101` | 400 | `VALIDATION_ERROR` для поля `size`. Допустимый размер — от 1 до 100. |
| `GET /api/v1/bookings?status=UNKNOWN` | 400 | `VALIDATION_ERROR` для поля `status`. Допустимые значения — `ACTIVE` и `CANCELLED`. |
| `GET /api/v1/bookings/00000000-0000-0000-0000-000000000001` от Anna | 200 | Все восемь полей `BookingResponse`. Статус `ACTIVE`, `createdAt=2026-10-01T09:01:00Z`, слот Orion с `09:00Z` до `10:00Z`. |

Для сравнения профилей запусти второй процесс с `memory` на порту `8081` и отправь ему тот же запрос комнат с `minCapacity=8&page=0&size=2`.

```bash
./mvnw spring-boot:run -Dspring-boot.run.profiles=memory \
  -Dspring-boot.run.arguments=--server.port=8081
curl -i 'http://localhost:8081/api/v1/rooms?minCapacity=8&page=0&size=2'
```

[Пять фактических планов `EXPLAIN (ANALYZE, BUFFERS)` и контрольный SQL](query-plans.md#планы-запросов-api-в-booking_app) показывают работу двух существующих индексов для доступных слотов и `Seq Scan` по `bookings` для истории и подсчёта.

## SQL из журнала Hibernate

Ниже приведена форма фактических запросов с сокращёнными псевдонимами и JDBC-параметрами `?`.

### История бронирований до и после DTO-проекции

В базе `booking_app` сравнили один и тот же запрос от Anna до изменения и после него. Запрос `GET /api/v1/bookings?status=CANCELLED&page=0&size=2` вернул `200` в обоих случаях. Порядок и все восемь полей `BookingResponse` совпали. На странице были брони `20d66a0e…` и `…0003` с разными `slot_id`, `totalElements=3`.

| Запрос от Anna с `status=CANCELLED&page=0` | Текущий пользователь | Страница истории | `COUNT` | Отдельные чтения слотов | Всего `SELECT` |
|---|---:|---:|---:|---:|---:|
| До проекции, `size=2` | 1 | 1 | 1 | 2 | **5** |
| После проекции, `size=2` | 1 | 1 | 1 | 0 | **3** |
| После проекции, `size=3` | 1 | 1 | 1 | 0 | **3** |

При `size=3` на странице также была бронь `…0002`. Третий слот прочитан тем же запросом страницы. `open-in-view=false` сохраняется в профиле `postgres`.

В обоих вариантах первый запрос определяет текущего пользователя.

```sql
SELECT u.id, u.email, u.name, u.role
FROM public.users u
WHERE u.id = ?;
```

#### До проекции

Hibernate выбирал сущности броней и считал строки по тем же фильтрам. Сервис вызывал `slotRepository.findById()` для каждого элемента страницы. Последний запрос из блока выполнился дважды, по одному разу на каждый `slot_id`.

```sql
SELECT b.id, b.created_at, b.slot_id, b.status, b.user_id, b.version
FROM public.bookings b
WHERE b.user_id = ? AND b.status = ?
ORDER BY b.created_at DESC, b.id DESC
FETCH FIRST ? ROWS ONLY;

SELECT count(*)
FROM public.bookings b
WHERE b.user_id = ? AND b.status = ?;

SELECT s.id, s.ends_at, s.room_id, s.starts_at
FROM public.time_slots s
WHERE s.id = ?;
```

#### После проекции

Запрос страницы соединяет бронь с её слотом и выбирает все поля `BookingResponse`. Подсчёт выполняется по таблице броней с теми же фильтрами.

```sql
SELECT b.id, b.user_id, s.id, b.status, b.created_at,
       s.room_id, s.starts_at, s.ends_at
FROM public.bookings b
JOIN public.time_slots s ON s.id = b.slot_id
WHERE b.user_id = ? AND b.status = ?
ORDER BY b.created_at DESC, b.id DESC
FETCH FIRST ? ROWS ONLY;

SELECT count(b.id)
FROM public.bookings b
WHERE b.user_id = ? AND b.status = ?;
```

Для страницы `1` в запросе выборки появилось `OFFSET ? ROWS`. В истории без фильтра оба SQL-запроса используют только `user_id`. На неполной странице `1` с `CANCELLED` Spring Data вывел итог `3` из смещения `2` и одной полученной строки без отдельного `COUNT`. Для пустой страницы `2` подсчёт выполнялся.

### Ленивое чтение `BookingEntity.slot`

Отдельная [проверка Hibernate](../src/test/java/com/learning/booking/BookingSlotLazyLoadingSmoke.java) загрузила две исходные брони Orion (`…0001` и `…0002`) в одном persistence context двумя запросами по ID. При чтении `getSlot().getId()` дополнительных запросов не было. Первый вызов `getStartsAt()` для каждого слота вызвал по одному `SELECT` из `time_slots`. Повторное чтение времени первого слота использовало уже загруженные данные. Всего в этой проверке 4 `SELECT`. Это отдельный замер обращения к ленивой связи.

### Комнаты и слоты

Для `GET /api/v1/rooms?minCapacity=8&page=0&size=2` подтверждены `WHERE capacity >= ?`, `ORDER BY capacity, id` и `FETCH FIRST ? ROWS ONLY`. Подсчёт применяет тот же порог вместимости.

Для `availableOnly=true` PostgreSQL применяет отбор по периоду и доступности до ограничения страницы.

```sql
SELECT s.id, s.ends_at, s.room_id, s.starts_at
FROM public.time_slots s
WHERE s.room_id = ? AND s.starts_at >= ? AND s.starts_at < ?
  AND s.starts_at > ?
  AND NOT EXISTS (
    SELECT b.id FROM public.bookings b
    WHERE b.slot_id = s.id AND b.status = ?
  )
ORDER BY s.starts_at, s.id
FETCH FIRST ? ROWS ONLY;
```

Последний параметр подзапроса — `ACTIVE`. При `availableOnly=false` выборка слотов оставляет условия комнаты и периода. Флаг `available` использует `startsAt > now` и результат одного запроса по ID слотов полученной страницы.

```sql
SELECT b.slot_id
FROM public.bookings b
WHERE b.slot_id IN (?, ?) AND b.status = ?;
```

При пустой странице запрос активных броней пропускается. Дополнительно `./mvnw -o clean verify` на копии исходников подтвердил профиль `memory` с 14 успешными штатными тестами.
