# Транзакции записи в PostgreSQL

## Транзакционные границы

Spring открывает транзакцию при вызове `@Transactional`-метода сервиса через прокси. С методом, использующим стандартный `REQUIRED`, проверки и запись выполняются в одной транзакции. При вызове из контроллера Spring фиксирует транзакцию до возврата успешного результата. Если сервис присоединился к существующей транзакции, фиксацией управляет вызывающий код.

| Операция сервиса | Чтение и запись в профиле `postgres` | Успешный HTTP-статус |
| --- | --- | --- |
| `BookingService.createBooking` | Читает пользователя, слот и состояние бронирования. Адаптер выполняет `persist`, `flush` и `refresh`. `refresh` получает `createdAt` из PostgreSQL. | `201` |
| `BookingService.cancelBooking` | Читает бронь и пользователя, а для активной брони с разрешённым доступом также читает слот. `updateStatus` меняет статус управляемой сущности. Hibernate записывает изменение при `flush`. Для уже отменённой брони метод завершается без обновления. | `204` |
| `SlotService.createSlot` | Читает пользователя и комнату, проверяет дубликат и рассчитывает доступность. Адаптер вызывает `persist`, Hibernate выполняет `INSERT` при синхронизации контекста с БД. | `201` |

В профиле `memory` репозитории сохраняют записи в коллекциях процесса. Отмена заменяет доменный объект брони в хранилище экземпляром с новым статусом.

## Проверка фиксации и отката брони

[BookingRollbackSmoke](../src/test/java/com/learning/booking/BookingRollbackSmoke.java) вызывает `BookingService.createBooking` через отдельный Spring bean с `@Transactional`. В сценарии отката bean выбрасывает `BookingRollbackException` после получения `BookingResponse`. Исключение содержит UUID созданной брони. После выхода из bean тест выполняет `SELECT COUNT(*) FROM public.bookings WHERE id = ?` через `JdbcTemplate` и проверяет результат `0`. При обычном завершении контрольного вызова тест дополнительно фильтрует по `status = 'ACTIVE'` и проверяет результат `1`.

Для запуска требуется отдельная локальная база со свободными слотами `00000000-0000-0000-0000-000000000005` и `00000000-0000-0000-0000-000000000006` из V2. Профили `postgres,postgres-dev` активируются в тесте. Flyway применяет V1–V3 при запуске на пустой базе.

```sh
SPRING_DATASOURCE_URL='jdbc:postgresql://localhost:5432/booking_app_tx_check' \
SPRING_DATASOURCE_USERNAME="$(id -un)" \
SPRING_FLYWAY_ENABLED=true \
./mvnw -Dtest=BookingRollbackSmoke test
```

`shouldCommit` оставляет активную бронь на слоте `…0006`. Для повторного запуска обоих сценариев можно использовать свежую проверочную БД, изменив имя базы в JDBC URL.

### Контрольные запросы

```sql
SELECT current_database();

SELECT version, success
FROM public.flyway_schema_history
ORDER BY installed_rank;

SELECT s.id AS slot_id,
       s.starts_at AT TIME ZONE 'UTC' AS starts_at_utc,
       s.starts_at > CURRENT_TIMESTAMP AS is_future,
       b.id AS booking_id,
       b.status
FROM public.time_slots s
LEFT JOIN public.bookings b ON b.slot_id = s.id
WHERE s.id IN ('00000000-0000-0000-0000-000000000005',
               '00000000-0000-0000-0000-000000000006')
ORDER BY s.id;
```

### Результаты

Прогон от 11 декабря 2026 года выполнен на PostgreSQL 18.7 в базе `booking_app_tx_check`. В отчёте Maven Surefire два успешных теста без ошибок и пропусков. Hibernate отправил `INSERT INTO public.bookings (slot_id,status,user_id,version,id) VALUES (?,?,?,?,?)` в обоих сценариях. Отдельная сессия PostgreSQL подтвердила имя базы и успешное применение всех трёх миграций.

| Сценарий | Слот | Начало UTC | Состояние после завершения транзакции |
| --- | --- | --- | --- |
| `shouldRollback` | `00000000-0000-0000-0000-000000000005` | `2030-01-14 10:00:00` | Броней нет |
| `shouldCommit` | `00000000-0000-0000-0000-000000000006` | `2030-01-14 11:00:00` | Бронь `f8da6481-c25a-437e-871d-1cb7cb8708a1` в статусе `ACTIVE` |

## Конкурентное создание слотов и броней

Перед вставкой брони JPA проверяет наличие `ACTIVE` для конкретного `slot_id`. Перед вставкой слота проверяет пару `room_id, starts_at`. Запросы выбирают `id` с ограничением на одну строку. В ответе на создание нового слота поле `available` вычисляется по времени начала. В профиле `memory` обе проверки используют `anyMatch` по значениям хранилища под синхронизацией, без создания копии коллекции.

Уникальность при записи обеспечивает PostgreSQL. [Обработчик API](../src/main/java/com/learning/booking/controller/ApiExceptionHandler.java) читает SQLSTATE и имя ограничения из структурированных полей исключения PostgreSQL. Драйвер PostgreSQL JDBC доступен при компиляции. Предварительная проверка и нарушение соответствующего ограничения возвращают одинаковый `ErrorResponse`.

| Ограничение PostgreSQL | SQLSTATE | HTTP | `code` |
| --- | --- | --- | --- |
| `time_slots_room_start_key` | `23505` | `409` | `SLOT_ALREADY_EXISTS` |
| `bookings_one_active_per_slot_idx` | `23505` | `409` | `SLOT_ALREADY_BOOKED` |

Для остальных нарушений целостности, полученных от PostgreSQL, действует общий ответ `500 INTERNAL_ERROR`. Детали драйвера остаются в серверных логах.

### Параллельные POST через два процесса

Соберите JAR и используйте одну локальную проверочную БД в обоих процессах. Для POST слота запустите команду в двух терминалах с аргументами `8080 vera` и `8081 vera`. Для POST брони перезапустите процессы с аргументами `8080 anna` и `8081 boris`.

```sh
./mvnw clean package

run_booking() {
  SPRING_DATASOURCE_URL='jdbc:postgresql://localhost:5432/booking_app_tx_check' \
  SPRING_DATASOURCE_USERNAME="$(id -un)" \
  java -jar target/meeting-room-booking-0.0.1-SNAPSHOT.jar \
    --spring.profiles.active=postgres,postgres-dev \
    --server.port="$1" --app.demo-user="$2" \
    --logging.level.org.hibernate.SQL=DEBUG
}
```

В третьем терминале задайте свободный будущий час UTC для комнаты Luna и отправьте одинаковое тело на оба порта. Затем подставьте UUID из успешного ответа создания слота и выполните параллельные POST брони после перезапуска процессов.

```sh
ROOM_ID='00000000-0000-0000-0000-000000000004'
STARTS_AT='2099-01-16T14:00:00Z'
ENDS_AT='2099-01-16T15:00:00Z'

post_both() {
  result_dir=$(mktemp -d)
  for port in 8080 8081; do
    curl -sS -i -X POST "http://localhost:${port}$1" \
      -H 'Content-Type: application/json' --data "$2" > "$result_dir/$port.http" &
  done
  wait
  cat "$result_dir/8080.http" "$result_dir/8081.http"
}

SLOT_BODY=$(printf '{"startsAt":"%s","endsAt":"%s"}' "$STARTS_AT" "$ENDS_AT")
post_both "/api/v1/rooms/${ROOM_ID}/slots" "$SLOT_BODY"

SLOT_ID='<id из ответа 201>'
BOOKING_BODY=$(printf '{"slotId":"%s"}' "$SLOT_ID")
post_both /api/v1/bookings "$BOOKING_BODY"
```

### Проверка конфликта на INSERT

В отдельной сессии `psql` откройте транзакцию и вставьте слот на свободный час. Пока транзакция открыта, отправьте один POST слота с теми же комнатой и временем. Проверьте ожидание в сессии, держащей транзакцию, и выполните `COMMIT`. После фиксации POST должен вернуть `409 SLOT_ALREADY_EXISTS`.

```sql
\set room_id '00000000-0000-0000-0000-000000000004'
\set starts_at '2099-01-17T14:00:00Z'

BEGIN;
INSERT INTO public.time_slots (id, room_id, starts_at, ends_at)
VALUES (gen_random_uuid(), :'room_id'::uuid, :'starts_at'::timestamptz,
        :'starts_at'::timestamptz + interval '1 hour')
RETURNING id AS slot_id
\gset
```

После фиксации слота повторите проверку для брони на `:slot_id`. Оставьте вставку открытой, выполните POST `/api/v1/bookings` с этим UUID, подтвердите ожидание и зафиксируйте SQL-транзакцию. POST должен вернуть `409 SLOT_ALREADY_BOOKED`.

```sql
BEGIN;
INSERT INTO public.bookings (id, slot_id, user_id, status)
VALUES (gen_random_uuid(), :'slot_id'::uuid,
        '00000000-0000-0000-0000-000000000001'::uuid, 'ACTIVE')
RETURNING id AS booking_id
\gset
```

Один и тот же запрос используется в обоих сценариях после отправки POST и перед `COMMIT`. Ожидается `wait_event_type = 'Lock'` и `wait_event = 'transactionid'` для `INSERT` соответствующей таблицы.

```sql
SELECT pg_stat_clear_snapshot();

SELECT pid, wait_event_type, wait_event, query
FROM pg_stat_activity
WHERE datname = current_database()
  AND pg_backend_pid() = ANY(pg_blocking_pids(pid));

COMMIT;
```

Из отдельной сессии проверьте число строк и UUID. Для параллельного POST брони UUID должен совпадать с `Location`. Для конфликта после контролируемого ожидания должна сохраниться строка, которую вставила SQL-сессия.

При запуске новой сессии `psql` задайте переменные `room_id`, `starts_at` и `slot_id` параметрами `-v` или командами `\set`.

```sql
SELECT current_database();

SELECT id, room_id, starts_at AT TIME ZONE 'UTC' AS starts_at_utc
FROM public.time_slots
WHERE room_id = :'room_id'::uuid AND starts_at = :'starts_at'::timestamptz;

SELECT id, user_id, slot_id, status
FROM public.bookings
WHERE slot_id = :'slot_id'::uuid AND status = 'ACTIVE';
```

### Результаты проверки

Прогон от 14 декабря 2026 года выполнен на PostgreSQL 18.7 в базе `booking_app_tx_check`. Сохранённые строки повторно проверены SQL-запросами.

| Сценарий | HTTP | Сохранённая запись |
| --- | --- | --- |
| Два POST слота Luna на `2030-01-16 14:00 UTC` | `8081 → 201`, `8080 → 409 SLOT_ALREADY_EXISTS` | Один слот `608ebfa6-969f-4775-957a-ade097e98e35` |
| Два POST брони этого слота | `8080 → 201`, `8081 → 409 SLOT_ALREADY_BOOKED` | Одна `ACTIVE`-бронь Anna `0babb849-d814-4b49-a6fb-e6ae195356f8`. UUID совпал с `Location`. |
| POST слота Luna на `2030-01-17 14:00 UTC` при открытой SQL-вставке | `409 SLOT_ALREADY_EXISTS` после ожидания `INSERT` | Один слот `400382cf-ee26-403d-bafd-20bd022ce4ac` |
| POST брони того же слота при открытой SQL-вставке | `409 SLOT_ALREADY_BOOKED` после ожидания `INSERT` | Одна `ACTIVE`-бронь `b6e88dc4-3830-404a-a0a2-8eca5060ba99` |
| POST слота Luna на `2030-01-17 15:00 UTC` после конфликта | `201` | Один слот `3e2b041d-c45d-4bb4-b310-08293b948ca4` |

В журнале параллельного POST брони зафиксирован `23505` для `bookings_one_active_per_slot_idx`. Для параллельных POST слота подтверждены HTTP-ответы и одна строка в БД. Источник отказа слота подтверждён в отдельном прогоне с контролируемым ожиданием.

Контрольный прогон в изолированной базе PostgreSQL 18.7 подтвердил ожидание `Lock / transactionid` и `23505` с нужным именем для обеих вставок. После каждого конфликта запись на свободный ключ вернула `201`. SQL-логи подтвердили фильтры по паре ключей для обеих проверок. Maven собрал исполняемый JAR, прошли все 14 штатных тестов и две контрольные проверки сопоставления ошибок, включая общий `500` для нарушений PK, FK и CHECK.

## Блокировки при отмене брони

`BookingService.cancelBooking` читает бронь по UUID через `findForUpdateById` в транзакции сервиса. В профиле `postgres` метод использует `@Lock(PESSIMISTIC_WRITE)`. В PostgreSQL Hibernate выполняет `SELECT … FOR NO KEY UPDATE`, и блокировка строки удерживается до завершения транзакции. Проверка прав предшествует проверке статуса. Для `CANCELLED` сервис возвращает управление контроллеру без изменения строки. GET использует обычный `findById`. [Сервис отмены](../src/main/java/com/learning/booking/service/BookingService.java) · [JPA-репозиторий](../src/main/java/com/learning/booking/repository/BookingJpaRepository.java)

### Проверка DELETE

Запустите приложение с профилями `postgres,postgres-dev` и `--app.demo-user=anna`. Используйте `ACTIVE`-бронь Anna с будущим временем начала слота. UUID ниже относится к проверенному прогону. Для повторного прогона подставьте UUID новой активной брони.

```sh
BOOKING_ID='00000000-0000-0000-0000-000000000001'
BOOKING_URL="http://localhost:8080/api/v1/bookings/${BOOKING_ID}"

curl -sS -i "$BOOKING_URL"
curl -sS -i -X DELETE "$BOOKING_URL"
curl -sS -i -X DELETE "$BOOKING_URL"
```

Первый DELETE считывает строку с блокировкой и меняет статус. Повторный DELETE считывает уже отменённую бронь с той же блокировкой и снова возвращает `204`. В журнале первого вызова присутствует `UPDATE`. В журнале повтора присутствует только блокирующее чтение брони.

```sql
-- Ключевые части запросов Hibernate
SELECT b.id, b.created_at, b.slot_id, b.status, b.user_id, b.version
FROM public.bookings b WHERE b.id = ? FOR NO KEY UPDATE OF b;
UPDATE public.bookings SET slot_id = ?, status = ?, user_id = ?, version = ?
WHERE id = ? AND version = ?;
```

Ожидание блокировки можно воспроизвести на другой активной брони. В отдельной сессии `psql` задайте UUID через параметр psql `-v booking_id=…`, удержите блокировку строки, отправьте GET и затем DELETE с тем же UUID. GET возвращает `200`, DELETE ждёт. В сессии `psql` проверьте ожидание [запросом к `pg_stat_activity`](#проверка-конфликта-на-insert), затем снимите блокировку командой `COMMIT`.

```sql
BEGIN;
SELECT id FROM public.bookings WHERE id = :'booking_id'::uuid FOR NO KEY UPDATE;
-- После проверки ожидания в pg_stat_activity
COMMIT;
```

### Проверка конфликта `@Version`

[BookingOptimisticLockSmoke](../src/test/java/com/learning/booking/BookingOptimisticLockSmoke.java) считывает одну `ACTIVE`-бронь в двух независимых `EntityManager` и проверяет равенство исходных версий. Первая транзакция фиксирует `CANCELLED`. Вторая пытается записать изменение с исходной версией. Тест ожидает `OptimisticLockException` на `flush` и откатывает вторую транзакцию, если она ещё активна. Третий `EntityManager` проверяет статус `CANCELLED` и увеличение версии ровно на единицу.

Для повторного запуска используйте UUID отдельной активной брони в локальной проверочной БД. Первая транзакция теста фиксирует отмену этой записи.

```sh
OPTIMISTIC_BOOKING_ID='<UUID отдельной активной брони>'
./mvnw -Dtest=BookingOptimisticLockSmoke \
  -Dspring.datasource.url=jdbc:postgresql://localhost:5432/booking_app_tx_check \
  -Dspring.datasource.username="$(id -un)" \
  -DbookingId="$OPTIMISTIC_BOOKING_ID" test
```

После прогона проверьте итоговое состояние запросом из отдельного подключения. Ниже указаны UUID записей первого прогона.

```sql
SELECT id, status, version
FROM public.bookings
WHERE id IN ('00000000-0000-0000-0000-000000000001',
             'b6e88dc4-3830-404a-a0a2-8eca5060ba99')
ORDER BY id;
```

### Результаты

Прогон от 14 декабря 2026 года выполнен на PostgreSQL 18.7 в базе `booking_app_tx_check`. Итоговые строки подтверждены отдельным чтением из PostgreSQL.

| Проверка | Результат | Состояние в БД |
| --- | --- | --- |
| Отмена `00000000-0000-0000-0000-000000000001` | Первый DELETE вернул `204`. Hibernate выполнил `FOR NO KEY UPDATE` и один `UPDATE` с проверкой версии. Повторный DELETE выполнил блокирующее чтение без повторного обновления. | `CANCELLED`, версия `1` |
| `BookingOptimisticLockSmoke` для `b6e88dc4-3830-404a-a0a2-8eca5060ba99` | 1 тест прошёл. В логе два `UPDATE` с условиями по UUID и версии. Второй вызов `flush` выбросил ожидаемый `OptimisticLockException`. | `CANCELLED`, версия `1` |

Контрольный прогон в изолированной базе подтвердил ожидание DELETE (`Lock / transactionid`), оба ответа `204` и один `UPDATE`. GET вернул `200` при удерживаемой блокировке. `BookingOptimisticLockSmoke` повторно прошёл на отдельной активной записи. Сборка JAR и 14 штатных тестов `memory` прошли.

## Повторная отмена, права и временная граница

После отмены слот можно забронировать снова, пока его начало в будущем. Отменённая бронь сохраняет UUID и `createdAt` и остаётся в истории владельца. Проверка прав предшествует проверке статуса, поэтому чужой пользователь получает `403 FORBIDDEN` для активной и отменённой брони. [Контракт отмены](api-contract.md#отмена-и-повторные-запросы)

### HTTP-запросы и проверка записей

Для повторного бронирования используйте будущий свободный слот. От `anna` отправьте POST, два DELETE по UUID из первого `Location` и ещё один POST на тот же слот. В истории сравните UUID и `createdAt` обеих записей.

```sh
BASE='http://localhost:8080'
SLOT_ID='<UUID свободного будущего слота>'
BODY=$(printf '{"slotId":"%s"}' "$SLOT_ID")

curl -sS -i -X POST "$BASE/api/v1/bookings" \
  -H 'Content-Type: application/json' --data "$BODY"

FIRST_ID='<UUID первой брони>'
curl -sS -i -X DELETE "$BASE/api/v1/bookings/$FIRST_ID"
curl -sS -i -X DELETE "$BASE/api/v1/bookings/$FIRST_ID"

curl -sS -i -X POST "$BASE/api/v1/bookings" \
  -H 'Content-Type: application/json' --data "$BODY"
curl -sS "$BASE/api/v1/bookings?page=0&size=100"
```

Для конкурентной отмены запустите оба процесса от `anna` с одной БД. Выберите свежую `ACTIVE`-бронь и сверяйте версию до и после двух запросов.

```sh
BOOKING_ID='<UUID активной брони Anna>'
curl -sS -i -X DELETE "http://localhost:8080/api/v1/bookings/$BOOKING_ID" &
curl -sS -i -X DELETE "http://localhost:8081/api/v1/bookings/$BOOKING_ID" &
wait
```

Для проверки прав используйте `anna` на `8080`, `boris` на `8081` и один UUID активной брони Anna. Выполните DELETE сначала на `8081`, затем на `8080` и снова на `8081`. После каждого запроса считывайте состояние в отдельной SQL-сессии.

```sql
SELECT id, slot_id, status, created_at AT TIME ZONE 'UTC' AS created_at_utc, version
FROM public.bookings
WHERE id = :'booking_id'::uuid;
```

Для проверки истории на уровне БД выполните тот же запрос с условием `WHERE slot_id = :'slot_id'::uuid`. Передайте UUID в `psql` через `-v` или `\set`.

### Проверка границы `startsAt`

[BookingTimeBoundarySmoke](../src/test/java/com/learning/booking/BookingTimeBoundarySmoke.java) и [BookingAdminTimeBoundarySmoke](../src/test/java/com/learning/booking/BookingAdminTimeBoundarySmoke.java) используют `MockMvc`, PostgreSQL и общий `@Primary Clock`, зафиксированный на `2030-01-23T12:00:00Z`. Контексты используют `anna` (владелец) и `vera` (администратор). Для пустой проверочной БД примените V1–V3 с профилями `postgres,postgres-dev`, затем добавьте фиксированные записи из следующего блока. В `booking_app_tx_check` эти записи уже есть.

```sql
BEGIN;

INSERT INTO public.time_slots (id, room_id, starts_at, ends_at)
VALUES
  ('2a5274de-91c6-4368-a3c9-4f0069c9c540', '00000000-0000-0000-0000-000000000001',
   '2030-01-23T12:00:00Z', '2030-01-23T13:00:00Z'),
  ('276e58e4-6f5e-4b7c-9cd4-8792d7d1df26', '00000000-0000-0000-0000-000000000001',
   '2030-01-23T11:00:00Z', '2030-01-23T12:00:00Z'),
  ('b6fbef6b-1a73-4d66-bcfd-93e78e241bd0', '00000000-0000-0000-0000-000000000002',
   '2030-01-23T12:00:00Z', '2030-01-23T13:00:00Z');

INSERT INTO public.bookings (id, slot_id, user_id, status, version)
VALUES
  ('3fc1f22a-ba80-459a-b225-3abc37a1778a', '2a5274de-91c6-4368-a3c9-4f0069c9c540',
   '00000000-0000-0000-0000-000000000001', 'ACTIVE', 0),
  ('c8cb9859-e969-44ad-a31a-d6faeb527d83', '276e58e4-6f5e-4b7c-9cd4-8792d7d1df26',
   '00000000-0000-0000-0000-000000000001', 'CANCELLED', 1);

COMMIT;
```

```sh
./mvnw -Dtest=BookingTimeBoundarySmoke,BookingAdminTimeBoundarySmoke \
  -Dspring.datasource.url=jdbc:postgresql://localhost:5432/booking_app_tx_check \
  -Dspring.datasource.username="$(id -un)" test
```

```sql
SELECT id, status, created_at AT TIME ZONE 'UTC' AS created_at_utc, version
FROM public.bookings
WHERE id IN ('3fc1f22a-ba80-459a-b225-3abc37a1778a',
             'c8cb9859-e969-44ad-a31a-d6faeb527d83')
ORDER BY id;

SELECT COUNT(*) AS booking_count
FROM public.bookings
WHERE slot_id = 'b6fbef6b-1a73-4d66-bcfd-93e78e241bd0';
```

### Результаты

Прогон от 14 декабря 2026 года выполнен в `booking_app_tx_check` на PostgreSQL 18.7.

| Сценарий | HTTP | Состояние после проверки |
| --- | --- | --- |
| Повторное бронирование слота `767dc274-9ad1-424d-9916-cc2ba1fcaf60` | `201 → 204 → 204 → 201` | Первая бронь `ebe3cb57-5459-4912-8b4f-6c01ba879c26` стала `CANCELLED`, версия `1`, `createdAt = 2026-12-14T13:34:06.117859Z`. Новая `1f12bf7b-ccc0-41c7-bd41-3f89f3cc33fd` появилась в истории как `ACTIVE`, версия `0`, `createdAt = 2026-12-14T13:34:06.314321Z`. |
| Два параллельных DELETE новой брони `1f12bf7b-ccc0-41c7-bd41-3f89f3cc33fd` через `8080` и `8081` | `204` и `204`, оба без тела | Одна запись `CANCELLED`, версия `1`, тот же `createdAt`. |
| DELETE брони `0babb849-d814-4b49-a6fb-e6ae195356f8` от Boris, Anna, Boris | `403 FORBIDDEN → 204 → 403 FORBIDDEN` | После отмены Anna и последнего запроса Boris запись осталась `CANCELLED`, версия `1`. |
| DELETE брони `3fc1f22a-ba80-459a-b225-3abc37a1778a` при `startsAt == now` | `409 CANCELLATION_CLOSED` для Anna и Vera | `ACTIVE`, версия `0`, `createdAt = 2026-12-14T14:00:55.019301Z`. |
| Повторный DELETE `c8cb9859-e969-44ad-a31a-d6faeb527d83` через час после начала | `204`, пустое тело | `CANCELLED`, версия `1`, `createdAt = 2026-12-14T14:02:53.629112Z`. Данные до и после одинаковы. |
| POST брони на `b6fbef6b-1a73-4d66-bcfd-93e78e241bd0` при `startsAt == now` | `409 SLOT_ALREADY_STARTED` | `booking_count = 0` до и после POST. |

В отдельном прогоне оба параллельных DELETE дождались освобождения блокировки и вернули `204`. Hibernate выполнил один `UPDATE`. Для `403` от Boris сверены статус, версия и `created_at` до и после обоих запросов. Все четыре теста с фиксированным `Clock` и 14 штатных тестов `memory` прошли. JAR собран.
