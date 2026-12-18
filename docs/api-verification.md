# Приёмочная проверка REST API

Ручной прогон с профилем `memory` выполнен 26 ноября 2026 года на localhost:8080. Проверены все восемь операций из [контракта API](api-contract.md). В ответах с датами время указано в UTC. [Приёмка с PostgreSQL](#приёмка-rest-api-на-postgresql)

## Сборка и запуск JAR

26 ноября 2026 года `./mvnw clean verify` завершилась с `BUILD SUCCESS` на Microsoft OpenJDK `21.0.13.0.2` и Maven `3.10.0`. Surefire зафиксировал 14 тестов, 0 падений, 0 ошибок и 0 пропусков. В итог входят четыре запуска параметризованного теста на форму JSON.

Исполняемый `meeting-room-booking-0.0.1-SNAPSHOT.jar` запущен от Anna на порту `8080`.

```bash
java -jar target/meeting-room-booking-0.0.1-SNAPSHOT.jar --app.demo-user=anna
```

| Проверка на запущенном JAR | Фактический результат |
|---|---|
| `GET /api/v1/rooms?minCapacity=8&size=2` | `200 OK`, `application/json`. Vega и Sirius в этом порядке, `page=0`, `size=2`, `totalElements=3`. |
| `/v3/api-docs` и `/swagger-ui/index.html` | Спецификация и интерфейс открылись. В Swagger UI отображались все восемь операций. |
| `POST /api/v1/bookings` через Swagger UI | `201 Created` для свободного слота Orion `00000000-0000-0000-0000-000000000002`. Статус `ACTIVE`, `Location: /api/v1/bookings/269d20e0-f8c0-49d9-9974-3179a4d165b7`. |
| GET по `Location` | `200 OK`. Все восемь полей совпали с ответом на POST, включая `id=269d20e0-f8c0-49d9-9974-3179a4d165b7` и `createdAt=2026-11-26T09:26:36.886802Z`. |

## Как повторить прогон

Запускай приложение по [README](../README.md), выбирая `--app.demo-user=anna`, `--app.demo-user=boris` или `--app.demo-user=vera`. При смене пользователя перезапусти приложение. В профиле `memory` каждый запуск восстанавливает исходные данные, поэтому всю цепочку создания, отмены и повторной брони выполняй в одном процессе Anna. Для проверки прав используй исходную бронь Anna с UUID `00000000-0000-0000-0000-000000000001`.

Пути в таблицах приведены относительно `/api/v1`. Запросы сохранены в файлах [комнат](../requests/rooms.http), [слотов](../requests/slots.http), [бронирований](../requests/bookings.http) и [проверок ошибок](../requests/week-4-errors.http). У Orion UUID `00000000-0000-0000-0000-000000000001`, у Luna — `00000000-0000-0000-0000-000000000004`.

## Anna — списки и бронирование

| Запрос | HTTP | Фактический результат |
|---|---:|---|
| `GET /rooms?minCapacity=8&page=0&size=2` | 200 | Vega, затем Sirius. `page=0`, `size=2`, `totalElements=3`. |
| Тот же запрос с `page=2` | 200 | `items=[]`, `page=2`, `size=2`, `totalElements=3`. |
| `GET /rooms/{orionId}/slots` за 14 января 2030 года, период `[09:00Z, 11:00Z)` | 200 | Слот на `09:00Z` занят, слот на `10:00Z` свободен. Слот на `11:00Z` за пределами периода. `totalElements=2`. |
| Тот же запрос с `availableOnly=true` | 200 | Только свободный слот на `10:00Z`, `totalElements=1`. |

Для бронирования выбран свободный слот `00000000-0000-0000-0000-000000000002`.

| Запрос | HTTP | Фактический результат |
|---|---:|---|
| `POST /bookings` со свободным `slotId` | 201 | Создана бронь `ee8cce7c-5b0f-41f7-bd44-5a27ff7d30e4` со статусом `ACTIVE`. Заголовок `Location: /api/v1/bookings/ee8cce7c-5b0f-41f7-bd44-5a27ff7d30e4` совпал с `id`. |
| GET по `Location` | 200 | Все восемь полей совпали с ответом на POST. |
| Повторный POST на занятый слот, затем GET первой брони | 409 → 200 | `SLOT_ALREADY_BOOKED`, `fieldErrors=[]`. Первая бронь осталась `ACTIVE` с прежними полями. |
| Два DELETE первой брони, затем GET | 204 → 204 → 200 | Оба DELETE с пустым телом. При чтении изменился только `status` на `CANCELLED`. Сохранились `id` и `createdAt=2026-11-26T08:30:24.447836Z`. |
| POST на освободившийся слот, затем GET новой брони | 201 → 200 | Новая `ACTIVE`-бронь с UUID `b92e0251-58bc-4a61-b47b-8492635f1014` и `createdAt=2026-11-26T08:35:39.617845Z`. |
| `GET /bookings?status=ACTIVE&size=100` и тот же запрос со статусом `CANCELLED` | 200 → 200 | В присланной выборке по выбранному слоту новая бронь найдена в `ACTIVE`, первая — в `CANCELLED`. |

## Anna и Boris — отказы и права доступа

| Пользователь | Запрос | HTTP | Фактический результат |
|---|---|---:|---|
| Anna | `POST /rooms` и `POST /rooms/{orionId}/slots` с корректными телами | 403, 403 | `FORBIDDEN`, `fieldErrors=[]` в обоих ответах. |
| Anna | `POST /bookings` с `slotId="abc"` | 400 | `VALIDATION_ERROR`, ошибка поля `slotId`. |
| Anna | `POST /bookings` с `slotId="ffffffff-ffff-ffff-ffff-ffffffffffff"` | 404 | `SLOT_NOT_FOUND`, `fieldErrors=[]`. |
| Boris | GET и DELETE исходной брони Anna | 403, 403 | `FORBIDDEN`, `fieldErrors=[]` в обоих ответах. |
| Boris | GET слотов Orion после отказа в отмене | 200 | Слот на `09:00Z` остался занят (`available=false`). |

## Vera — доступ администратора

| Запрос | HTTP | Фактический результат |
|---|---:|---|
| GET исходной брони Anna, DELETE и повторный GET | 200 → 204 → 200 | До отмены `ACTIVE`, у DELETE пустое тело. После отмены `CANCELLED`, исходные `id` и `createdAt=2026-10-01T09:01:00Z` сохранились. |
| `GET /bookings` после отмены чужой брони | 200 | Собственная история Vera пуста, `totalElements=0`. |
| GET слотов Luna | 200 | `items=[]`, `totalElements=0`. |
| GET слотов комнаты `ffffffff-ffff-ffff-ffff-ffffffffffff` | 404 | `ROOM_NOT_FOUND`, `fieldErrors=[]`. |
| `POST /rooms` | 201 | Создана комната `fb035ed1-b4e2-4153-a90f-fc595abcb351`. |
| `POST /rooms/{newRoomId}/slots` с интервалом `2026-11-26T09:00:00Z` – `2026-11-26T10:00:00Z` | 201 | Создан слот `18f04ffa-7ccd-47b3-8cac-562ba09f68cd`. `roomId` совпал с UUID новой комнаты, `available=true` на момент ответа. |
| Повтор POST слота с тем же началом в той же комнате | 409 | `SLOT_ALREADY_EXISTS`, `fieldErrors=[]`. |
| POST слота длительностью 59 минут | 400 | `VALIDATION_ERROR`, поле `endsAt`, сообщение «Слот должен длиться 60 минут». |

Для повторения проверки создания с доступным слотом выбери часовой интервал, который ещё впереди.

## Валидация и разбор JSON

Все семь запросов вернули `400 Bad Request` с `Content-Type: application/json`.

| Запрос | `code` | `fieldErrors` |
|---|---|---|
| `GET /bookings?size=101` | `VALIDATION_ERROR` | `size` — размер страницы должен быть от 1 до 100. |
| `GET /bookings?status=PENDING` | `VALIDATION_ERROR` | `status` — допустимы `ACTIVE` и `CANCELLED`. |
| GET слотов Orion с `to=2030-01-14T11:00:00` без смещения | `VALIDATION_ERROR` | `to` — неверный формат параметра. |
| POST брони с корректным `slotId` и дополнительным полем `userId` | `VALIDATION_ERROR` | `userId` — неизвестное поле. |
| POST брони с телом `{"slotId":123}` | `VALIDATION_ERROR` | `slotId` — неверный тип или формат. |
| POST брони с оборванным телом `{"slotId":` | `MALFORMED_JSON` | `[]` |
| POST брони с телом `null {}` | `MALFORMED_JSON` | `[]` |

Для последней проверки отправь `null {}` как исходное тело POST в `/api/v1/bookings` с `Content-Type: application/json`. Ответ подтверждает обработку двух корневых JSON-значений. Этот случай также проверяет [параметризованный тест MockMvc](../src/test/java/com/learning/booking/MeetingRoomBookingApplicationTests.java).

## Параллельные запросы и граничные случаи

- [Параллельный прогон от 25 ноября 2026 года](error-handling-verification.md#параллельный-post-от-anna) зафиксировал `201` и `409 SLOT_ALREADY_BOOKED`, после которых для слота осталась одна `ACTIVE`-бронь с UUID из `Location`.
- [Тесты BookingService](../src/test/java/com/learning/booking/service/BookingServiceTest.java) с фиксированным `Clock` покрывают отказ создания и отмены активной брони при `startsAt == now`. Ошибкам соответствуют `409 SLOT_ALREADY_STARTED` и `409 CANCELLATION_CLOSED`.
- [Тест ApiExceptionHandler](../src/test/java/com/learning/booking/controller/ApiExceptionHandlerTest.java) проверяет публичный ответ `500 INTERNAL_ERROR` при контролируемом исключении. Результат `500` взят из проверки обработчика.

## Приёмка REST API на PostgreSQL

15 декабря 2026 года проверены все восемь маршрутов на PostgreSQL `18.7` в базе `booking_app_acceptance`. Два экземпляра JAR использовали профили `postgres,postgres-dev` и одну БД. Anna работала на `8080`, Vera и Boris последовательно использовали `8081`. Начальный снимок содержал 4 комнаты, 3 пользователей, 8 слотов и 7 броней, включая отменённую бронь Vega. [Запуск и начальное состояние БД](postgresql-setup.md#чистая-установка-и-сохранность-брони-при-перезапуске)

### Маршруты и результаты

Пути в таблице приведены относительно `/api/v1`.

| Маршрут | Фактический результат |
|---|---|
| `GET /rooms` | `200` на страницах 0–2 при `minCapacity=8&size=2`. Vega и Sirius → Luna → пустая страница. Везде `totalElements=3`. У Vega `description=""`, у Luna `description=null`. |
| `GET /rooms/{roomId}/slots` | Orion за 14 января 2030 года в `[09:00Z, 11:00Z)` вернул 09:00 (`available=false`) и 10:00 (`available=true`). При `availableOnly=true` остался 10:00, `totalElements=1`. Период `[12:00Z, 13:00Z)` дал `200` и пустую страницу с `totalElements=0`. Для неизвестной комнаты получен `404 ROOM_NOT_FOUND`. |
| `GET /bookings` | У Anna четыре брони, из них три `CANCELLED`. С `status=CANCELLED&size=2` страницы 0–2 содержали 2, 1 и 0 элементов при `totalElements=3`. Более свежая бронь Vega шла первой, при равном `createdAt` UUID шли по убыванию. У Vera `items=[]` и `totalElements=0`. |
| `POST /rooms` | Anna получила `403 FORBIDDEN`, запрос к БД вернул 0 строк. Vera получила `201`. Создана одна комната Atlas Acceptance `0462513f-7110-4d5a-9af0-40e5f5d416f7`, вместимость 6, проектор отсутствует, описание — пустая строка. |
| `POST /rooms/{roomId}/slots` | Anna получила `403 FORBIDDEN`, запрос к БД вернул 0 строк. Vera получила `201` для слота `343caa5c-de21-4609-ace4-9e7b931864a0` в Atlas Acceptance на 16 января 2030 года с 14:00 до 15:00 UTC. Повтор дал `409 SLOT_ALREADY_EXISTS`. После отказа у пары `(room_id, starts_at)` сохранилась одна строка с исходным UUID. |
| `POST /bookings` | Первая бронь Orion от Anna получила `201` и `Location` с UUID `eea78425-05e8-49bc-bdb0-5b3e7bd2216e`. Повтор на занятый слот дал `409 SLOT_ALREADY_BOOKED`. Для неизвестного слота получен `404 SLOT_NOT_FOUND`. После отмены новый POST дал `201` с UUID `7960c4f8-a5c7-4d2c-9f5f-b73ba628cd02`. |
| `GET /bookings/{id}` | GET по `Location` от Anna дал `200`, все восемь полей совпали с POST. Boris получил `403 FORBIDDEN` для этой брони. Vera получила `200` для исходной брони Anna. Для неизвестного UUID получен `404 BOOKING_NOT_FOUND`. |
| `DELETE /bookings/{id}` | Boris получил `403 FORBIDDEN`, бронь Anna осталась `ACTIVE` с `version=0`. Первый и повторный DELETE от Anna дали `204` с пустым телом. Бронь сохранила UUID и `createdAt=2026-12-15T12:01:37.307370Z`. После обоих DELETE в БД остались `CANCELLED` и `version=1`. |

### Воспроизведение HTTP-запросов

Сними результаты списков до новых записей. Используй одну БД для обоих процессов. Для нового прогона подставляй UUID из текущих ответов `201`.

```bash
ANNA='http://localhost:8080/api/v1'
VERA='http://localhost:8081/api/v1'
ORION='00000000-0000-0000-0000-000000000001'
ORION_SLOT='00000000-0000-0000-0000-000000000002'
ANNA_BOOKING='00000000-0000-0000-0000-000000000001'
UNKNOWN='ffffffff-ffff-ffff-ffff-ffffffffffff'
SLOT_QUERY='from=2030-01-14T09:00:00Z&to=2030-01-14T11:00:00Z'

post_json() {
  curl -sS -i -H 'Content-Type: application/json' --data "$2" "$1"
}

for page in 0 1 2; do
  curl -sS -i "$ANNA/rooms?minCapacity=8&size=2&page=$page"
  curl -sS -i "$ANNA/bookings?status=CANCELLED&size=2&page=$page"
done
curl -sS -i "$ANNA/rooms/$ORION/slots?$SLOT_QUERY"
curl -sS -i "$ANNA/rooms/$ORION/slots?$SLOT_QUERY&availableOnly=true"
curl -sS -i "$ANNA/rooms/$ORION/slots?from=2030-01-14T12:00:00Z&to=2030-01-14T13:00:00Z"
curl -sS -i "$ANNA/rooms/$UNKNOWN/slots?$SLOT_QUERY"
curl -sS -i "$ANNA/bookings"
curl -sS -i "$VERA/bookings"
curl -sS -i "$VERA/bookings/$ANNA_BOOKING"
```

```bash
ROOM_JSON='{"name":"Atlas Acceptance","capacity":6,"hasProjector":false,"description":""}'
SLOT_JSON='{"startsAt":"2030-01-16T14:00:00Z","endsAt":"2030-01-16T15:00:00Z"}'
post_json "$ANNA/rooms" "$ROOM_JSON"
post_json "$VERA/rooms" "$ROOM_JSON"

ROOM_ID='0462513f-7110-4d5a-9af0-40e5f5d416f7'  # Подставь id из POST комнаты
post_json "$ANNA/rooms/$ROOM_ID/slots" "$SLOT_JSON"
post_json "$VERA/rooms/$ROOM_ID/slots" "$SLOT_JSON"
post_json "$VERA/rooms/$ROOM_ID/slots" "$SLOT_JSON"

BOOKING_JSON=$(printf '{"slotId":"%s"}' "$ORION_SLOT")
post_json "$ANNA/bookings" "$BOOKING_JSON"
BOOKING_ID='eea78425-05e8-49bc-bdb0-5b3e7bd2216e'  # Подставь id из Location
curl -sS -i "$ANNA/bookings/$BOOKING_ID"
post_json "$ANNA/bookings" "$BOOKING_JSON"
post_json "$ANNA/bookings" "{\"slotId\":\"$UNKNOWN\"}"
curl -sS -i "$ANNA/bookings/$UNKNOWN"
```

На порту `8081` останови Vera и запусти Boris, затем выполни проверки запрета и отмены.

```bash
BORIS='http://localhost:8081/api/v1'
curl -sS -i "$BORIS/bookings/$BOOKING_ID"
curl -sS -i -X DELETE "$BORIS/bookings/$BOOKING_ID"
curl -sS -i -X DELETE "$ANNA/bookings/$BOOKING_ID"
curl -sS -i -X DELETE "$ANNA/bookings/$BOOKING_ID"
post_json "$ANNA/bookings" "$BOOKING_JSON"
```

### Параллельное создание и проверка ошибок

Используй свободный слот из POST Vera. Для каждого нового прогона возьми новый слот. Отправь POST от Anna и Boris параллельно и сохрани оба ответа.

```bash
RACE_SLOT='343caa5c-de21-4609-ace4-9e7b931864a0'
RACE_JSON=$(printf '{"slotId":"%s"}' "$RACE_SLOT")
RACE_RESULTS=$(mktemp -d)

post_json "$ANNA/bookings" "$RACE_JSON" > "$RACE_RESULTS/anna.http" &
anna_pid=$!
post_json "$BORIS/bookings" "$RACE_JSON" > "$RACE_RESULTS/boris.http" &
boris_pid=$!
wait "$anna_pid"
wait "$boris_pid"
cat "$RACE_RESULTS/anna.http" "$RACE_RESULTS/boris.http"
```

Anna получила `201`, Boris — `409 SLOT_ALREADY_BOOKED`. В PostgreSQL сохранилась одна `ACTIVE`-бронь `d5809656-1caa-4d8b-951c-985cdce6ce63` с `version=0`. UUID совпал с `Location` и телом ответа Anna, владелец и `created_at` также совпали. В журнале проигравшего процесса не зафиксирован `INSERT` с `23505` по `bookings_one_active_per_slot_idx`. Срабатывание этого индекса на INSERT подтверждено отдельной проверкой. [Контроль конфликта на INSERT](jpa-transactions.md#проверка-конфликта-на-insert)

```bash
post_json "$ANNA/bookings" '{"slotId":'
post_json "$ANNA/bookings" '{"slotId":"abc"}'
curl -sS -i "$ANNA/bookings?size=0"
```

Все три запроса вернули `400`. Оборванный JSON дал `MALFORMED_JSON` с `fieldErrors=[]`. Неверный UUID и `size=0` дали `VALIDATION_ERROR` с полями `slotId` и `size` соответственно. Сценарии на границе `startsAt == now` описаны в отдельном разделе. [Проверка с фиксированным Clock](jpa-transactions.md#проверка-границы-startsat)

### Контрольные запросы PostgreSQL

Перед записью сравнивай выборку комнат и историю Anna с HTTP. Проверяй комнату и слот после запросов от каждого пользователя и после повторного POST. Сними итоговое состояние броней после гонки, затем повтори последние два запроса после проверок `400`.

```sql
SELECT current_database();

SELECT id, name, capacity, description
FROM public.rooms
WHERE capacity >= 8
ORDER BY capacity, id
LIMIT 2 OFFSET 0;

SELECT status, count(*)
FROM public.bookings
WHERE user_id = '00000000-0000-0000-0000-000000000001'
GROUP BY status;

SELECT id, name, capacity, has_projector, description
FROM public.rooms
WHERE name = 'Atlas Acceptance';

\set room_id '0462513f-7110-4d5a-9af0-40e5f5d416f7'
SELECT id, room_id, starts_at, ends_at
FROM public.time_slots
WHERE room_id = :'room_id'::uuid
  AND starts_at = TIMESTAMPTZ '2030-01-16T14:00:00Z';

SELECT count(*) AS bookings_total
FROM public.bookings;

\set race_slot '343caa5c-de21-4609-ace4-9e7b931864a0'
SELECT id, user_id, slot_id, status, version,
       created_at AT TIME ZONE 'UTC' AS created_at_utc
FROM public.bookings
WHERE slot_id IN ('00000000-0000-0000-0000-000000000002', :'race_slot'::uuid)
ORDER BY slot_id, id;
```

До записи у Anna было 1 `ACTIVE` и 3 `CANCELLED`. До и после запросов с ответом `400` в БД осталось **10 броней**, а строки обоих слотов сохранили UUID, статусы и версии.

| Слот | Бронь | Статус | Версия |
|---|---|---|---:|
| Orion, 10:00 UTC | `00000000-0000-0000-0000-000000000002` | `CANCELLED` | 0 |
| Orion, 10:00 UTC | `eea78425-05e8-49bc-bdb0-5b3e7bd2216e` | `CANCELLED` | 1 |
| Orion, 10:00 UTC | `7960c4f8-a5c7-4d2c-9f5f-b73ba628cd02` | `ACTIVE` | 0 |
| Atlas Acceptance, 14:00 UTC | `d5809656-1caa-4d8b-951c-985cdce6ce63` | `ACTIVE` | 0 |
