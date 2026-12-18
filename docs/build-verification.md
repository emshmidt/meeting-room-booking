# Проверка сборки, тестов и запуска

## Сборка от 18 декабря 2026 года

Команда из корня репозитория.

```bash
./mvnw -Dspring.profiles.active=memory clean verify
```

На Java `21.0.13.0.2` сборка завершилась с `BUILD SUCCESS`. Maven Surefire зафиксировал 14 тестов, 0 падений, 0 ошибок и 0 пропусков. Профиль `memory` подтверждён в XML-отчёте.

| Набор тестов | Тестов |
|---|---:|
| `MeetingRoomBookingApplicationTests` | 5 |
| `ApiExceptionHandlerTest` | 1 |
| `BookingServiceTest` | 7 |
| `RoomServiceTest` | 1 |
| **Всего** | **14** |

Отчёты Surefire находятся в `target/surefire-reports`.

Сборка создала `target/meeting-room-booking-0.0.1-SNAPSHOT.jar`. Манифест JAR содержит точку входа `org.springframework.boot.loader.launch.JarLauncher`.

## Запуск BookingPersistenceAcceptanceSmoke

Используй `booking_app_tx_check` или отдельную тестовую БД с миграциями V1–V3. V2 добавляет комнату Luna, пользователя Anna и отменённые брони для проверки истории. [Подготовка PostgreSQL](postgresql-setup.md)

Подключись к выбранной БД через `psql` и выполни SQL. Повторный запуск сохраняет слот с тем же UUID.

```sql
INSERT INTO public.time_slots (id, room_id, starts_at, ends_at)
VALUES (
    '44aba240-5543-4acb-9e10-ae9653b154e5',
    '00000000-0000-0000-0000-000000000004',
    TIMESTAMPTZ '2031-02-04T14:00:00Z',
    TIMESTAMPTZ '2031-02-04T15:00:00Z'
)
ON CONFLICT (id) DO NOTHING;

SELECT s.id, r.name AS room,
       s.starts_at AT TIME ZONE 'UTC' AS starts_at_utc,
       s.ends_at AT TIME ZONE 'UTC' AS ends_at_utc,
       (SELECT count(*) FROM public.bookings b
        WHERE b.slot_id = s.id AND b.status = 'ACTIVE') AS active_bookings
FROM public.time_slots s
JOIN public.rooms r ON r.id = s.room_id
WHERE s.id = '44aba240-5543-4acb-9e10-ae9653b154e5';
```

Ожидается слот Luna с 14:00 до 15:00 UTC и `active_bookings = 0`. Запусти тест из корня репозитория с JDBC URL той же БД.

```bash
SPRING_DATASOURCE_URL='jdbc:postgresql://localhost:5432/booking_app_tx_check' \
SPRING_DATASOURCE_USERNAME="$(id -un)" \
./mvnw -Dtest=BookingPersistenceAcceptanceSmoke test
```

После прогона тест удаляет созданные им брони в `finally`. Слот остаётся доступен для следующего запуска.

## Проверка JAR с PostgreSQL и Swagger

18 декабря 2026 года JAR запущен на `localhost:8082` с профилями `postgres,postgres-dev` и пользователем `anna`. База `booking_app_acceptance` содержит результаты [HTTP-приёмки](api-verification.md#приёмка-rest-api-на-postgresql).

```bash
SPRING_DATASOURCE_URL='jdbc:postgresql://localhost:5432/booking_app_acceptance' \
SPRING_DATASOURCE_USERNAME="$(id -un)" \
java -jar target/meeting-room-booking-0.0.1-SNAPSHOT.jar \
  --spring.profiles.active=postgres,postgres-dev \
  --server.port=8082 --app.demo-user=anna
```

### Swagger UI и OpenAPI

Swagger UI по пути `/swagger-ui/index.html` вернул `200 OK`. Спецификация `/v3/api-docs` использует OpenAPI `3.1.0`. Все восемь маршрутов совпали с [контрактом API](api-contract.md).

```bash
BOOKING_BASE='http://localhost:8082'
open "$BOOKING_BASE/swagger-ui/index.html"

curl -fsS "$BOOKING_BASE/v3/api-docs" | jq -r '
  .paths | to_entries[] | .key as $path
  | .value | keys[]
  | select(. == "get" or . == "post" or . == "delete")
  | "\(ascii_upcase) \($path)"
'

curl -fsS "$BOOKING_BASE/v3/api-docs" | jq '{
  post201: .paths["/api/v1/bookings"].post.responses["201"],
  delete204: .paths["/api/v1/bookings/{id}"].delete.responses["204"]
}'
```

| Путь | Методы |
|---|---|
| `/api/v1/rooms` | `GET`, `POST` |
| `/api/v1/rooms/{roomId}/slots` | `GET`, `POST` |
| `/api/v1/bookings` | `GET`, `POST` |
| `/api/v1/bookings/{id}` | `GET`, `DELETE` |

Для `POST /api/v1/bookings` спецификация описывает `201` с обязательным заголовком `Location` и телом `BookingResponse`. Для `DELETE /api/v1/bookings/{id}` описан `204` с пустым телом.

### Создание и чтение брони

До создания брони поиск свободных слотов Vega в периоде `[2030-01-14T11:00:00Z, 2030-01-14T12:00:00Z)` вернул `200 OK` и одну запись `00000000-0000-0000-0000-000000000006` с `available=true` и `totalElements=1`. Для повторного прогона выбери свободный будущий слот.

```bash
VEGA='00000000-0000-0000-0000-000000000002'

curl -fsS -G "$BOOKING_BASE/api/v1/rooms/$VEGA/slots" \
  --data-urlencode 'from=2030-01-14T11:00:00Z' \
  --data-urlencode 'to=2030-01-14T12:00:00Z' \
  --data-urlencode 'availableOnly=true' | jq .
```

В Swagger UI отправлен `POST /api/v1/bookings` с телом запроса.

```json
{
  "slotId": "00000000-0000-0000-0000-000000000006"
}
```

POST вернул `201 Created` и `Location: /api/v1/bookings/cd38b8e8-194d-43bd-b9ef-762c607a07c5`. GET по полученному пути вернул `200 OK`. Все восемь полей ответа совпали с POST.

```bash
BOOKING_LOCATION='/api/v1/bookings/cd38b8e8-194d-43bd-b9ef-762c607a07c5'
curl -sS -i "$BOOKING_BASE$BOOKING_LOCATION"
```

```json
{
  "id": "cd38b8e8-194d-43bd-b9ef-762c607a07c5",
  "userId": "00000000-0000-0000-0000-000000000001",
  "slotId": "00000000-0000-0000-0000-000000000006",
  "status": "ACTIVE",
  "createdAt": "2026-12-18T11:33:50.847149Z",
  "roomId": "00000000-0000-0000-0000-000000000002",
  "startsAt": "2030-01-14T11:00:00Z",
  "endsAt": "2030-01-14T12:00:00Z"
}
```

Отдельное чтение из PostgreSQL подтвердило UUID, владельца Anna и слот. В базе сохранились `status=ACTIVE`, `version=0` и тот же момент создания `2026-12-18T11:33:50.847149Z`.

```sql
SELECT current_database();

SELECT id, user_id, slot_id, status, version,
       created_at AT TIME ZONE 'UTC' AS created_at_utc
FROM public.bookings
WHERE id = 'cd38b8e8-194d-43bd-b9ef-762c607a07c5';
```
