# Проверка создания брони

**Дата проверки:** 13.11.2026. Сценарий выполнен на актуальной сборке в одном процессе с `app.demo-user=anna` на порту 61993. При запуске загружен исходный набор данных. Выбран слот Orion 14 января 2030 года с 10:00 до 11:00 UTC. Его исходная бронь имеет статус CANCELLED.

## Реализованное поведение в профиле memory

- `CreateBookingRequest` принимает обязательный UUID `slotId`. `BookingService` получает пользователя через CurrentUserProvider, слот через TimeSlotRepository и время через Clock.
- Сервис проверяет существование слота, строго будущее начало и отсутствие ACTIVE-брони. Неверные данные, неизвестный слот, начавшийся слот и занятость представлены отдельными исключениями.
- `createBooking` синхронизирован. Чтение занятости, проверка и сохранение выполняются под одним монитором сервиса в пределах процесса. UUID, владелец, ACTIVE и `createdAt` назначаются сервером. Для `createdAt` используется тот же момент, что и для проверки начала слота.
- `BookingResponse` содержит пять полей брони и три поля слота. `BookingController` формирует `201 Created` и `Location` с UUID из тела ответа.

## Результаты HTTP-проверки

Запросы доступны в [bookings.http](../requests/bookings.http). В таблице указано время заголовка `Date`, переведённое в московское время (UTC+3). Все запросы выполнены в указанном порядке.

| Время, Москва | Запрос | HTTP | Фактический результат |
|---|---|---:|---|
| 17:28:48 | GET слотов Orion за `[10:00Z, 11:00Z)` | 200 | `available=true`, `totalElements=1`. |
| 17:28:48 | POST брони от Anna | 201 | Восемь полей, владелец Anna, статус ACTIVE. UUID в Location совпадает с id в теле. |
| 17:28:48 | Повтор POST для того же слота | 409 | Пустое тело. |
| 17:28:48 | GET того же периода после POST | 200 | Тот же слот, `available=false`, `totalElements=1`. |
| 17:28:48 | GET того же периода с `availableOnly=true` | 200 | `items=[]`, `totalElements=0`. |
| 17:28:48 | POST без slotId | 400 | Пустое тело. |
| 17:28:48 | POST с `slotId="abc"` | 400 | Преобразование UUID отклонено. |
| 17:28:48 | POST с UUID отсутствующего слота | 404 | Пустое тело. |

Ответ на создание содержал заголовок `Location: /api/v1/bookings/19c21124-e057-4a7c-846f-3c72ddc2ac91` и следующий JSON.

```json
{
  "id": "19c21124-e057-4a7c-846f-3c72ddc2ac91",
  "userId": "00000000-0000-0000-0000-000000000001",
  "slotId": "00000000-0000-0000-0000-000000000002",
  "status": "ACTIVE",
  "createdAt": "2026-11-13T14:28:48.236046Z",
  "roomId": "00000000-0000-0000-0000-000000000001",
  "startsAt": "2030-01-14T10:00:00Z",
  "endsAt": "2030-01-14T11:00:00Z"
}
```

## Сборка и тесты

`./mvnw package` завершился с `BUILD SUCCESS`. Maven выполнил следующие тесты.

| Набор | Тесты | Падения | Ошибки | Пропуски |
|---|---:|---:|---:|---:|
| com.learning.booking.MeetingRoomBookingApplicationTests | 1 | 0 | 0 | 0 |
| com.learning.booking.service.BookingServiceTest | 1 | 0 | 0 | 0 |
| com.learning.booking.service.RoomServiceTest | 1 | 0 | 0 | 0 |

`BookingServiceTest` использует Clock.fixed и репозитории в памяти. После успешного создания тест проверяет владельца, ACTIVE и `createdAt`. Повторный вызов бросает SlotAlreadyBookedException. Проверка репозитория подтверждает, что осталась одна запись с UUID первой брони.

## Воспроизведение

1. Выполнить `./mvnw package` из корня booking-training.
2. Запустить `java -jar target/meeting-room-booking-0.0.1-SNAPSHOT.jar --app.demo-user=anna`. При выборе другого порта обновить `baseUrl` в HTTP-файле.
3. Выполнить запросы по порядку. Для повторения с доступного слота начать с нового процесса. UUID созданной брони брать из нового ответа.

## Объём проверки

- Последовательный тест покрывает конфликт повторной брони и число сохранённых записей. Защита параллельных вызовов проверена чтением кода синхронизированного метода.
- Ветвь начавшегося слота проверена по исходникам. Граница `startsAt == now` относится к конфликту `409`.
- HTTP-проверка покрывает создание брони, заголовок `Location`, отказы и изменение доступности. Чтение самой брони по адресу из `Location` выходит за рамки текущего набора операций.
- Данные хранятся в памяти одного процесса. Личность выбирается серверной настройкой `app.demo-user`. Предметные ошибки возвращают HTTP-статус с пустым телом.

## Создание комнаты, слота и брони в PostgreSQL

Профиль `postgres` сохраняет новые комнаты, слоты и брони через JPA. При вставке брони PostgreSQL присваивает `created_at` через `DEFAULT CURRENT_TIMESTAMP`. Сервис возвращает значение из сохранённой строки в `BookingResponse.createdAt`. [Запуск API с PostgreSQL и журналом Hibernate](booking-read-verification.md#запуск-и-запросы)

### HTTP-запросы

Запусти приложение от `vera`. После создания комнаты подставь её UUID в `room_id` и создай слот.

```bash
curl -i 'http://localhost:8080/api/v1/rooms' \
  -H 'Content-Type: application/json' \
  -d '{"name":"Atlas PostgreSQL","capacity":6,"hasProjector":false}'

room_id='<UUID комнаты из ответа>'
curl -i "http://localhost:8080/api/v1/rooms/$room_id/slots" \
  -H 'Content-Type: application/json' \
  -d '{"startsAt":"2030-01-15T10:00:00Z","endsAt":"2030-01-15T11:00:00Z"}'
```

Перезапусти приложение от `anna` с тем же JDBC URL. Подставь UUID нового слота и сохрани `Location` из ответа. Выполни GET по этому адресу сразу и повтори его после перезапуска приложения от `anna`. Затем отправь тот же POST ещё раз.

```bash
slot_id='<UUID слота из ответа>'
curl -i 'http://localhost:8080/api/v1/bookings' \
  -H 'Content-Type: application/json' \
  -d "{\"slotId\":\"$slot_id\"}"

location='<путь из заголовка Location>'
curl -i "http://localhost:8080$location"
```

| Операция | HTTP | Результат исходного прогона |
|---|---:|---|
| Vera создаёт комнату | `201` | `Atlas PostgreSQL`, UUID `99c9c81f-f759-4068-b53e-06b719ebf03f`. |
| Vera создаёт слот для комнаты | `201` | UUID `015780f9-d669-437b-8feb-6fc2b43c50f0`, `available=true`. |
| Anna бронирует слот | `201` | `ACTIVE`, `Location: /api/v1/bookings/20d66a0e-bc2d-433d-8514-7602ea26c2f0`. |
| Anna читает бронь по `Location` до и после перезапуска | `200` оба раза | Все восемь полей совпали с ответом на создание. |
| Anna повторно бронирует занятый слот | `409` | `SLOT_ALREADY_BOOKED`, `fieldErrors=[]`. В БД осталась одна `ACTIVE`-бронь для слота. |

### Проверка записи в PostgreSQL

В журнале Hibernate вставка брони содержит `slot_id`, `status`, `user_id`, `version` и `id`. Колонка `created_at` опущена.

```sql
SELECT b.id, b.user_id, b.slot_id, b.status, b.created_at,
       s.room_id, s.starts_at, s.ends_at, b.version
FROM public.bookings b
JOIN public.time_slots s ON s.id = b.slot_id
WHERE b.id = '20d66a0e-bc2d-433d-8514-7602ea26c2f0';

SELECT count(*) AS active_bookings
FROM public.bookings
WHERE slot_id = '015780f9-d669-437b-8feb-6fc2b43c50f0'
  AND status = 'ACTIVE';
```

До отмены первый запрос показал `ACTIVE` и `version = 0`, второй вернул `1`. Время `2026-12-08 13:08:50.241792+03` в БД соответствует `2026-12-08T10:08:50.241792Z` в JSON. При воспроизведении используй UUID из новых ответов. [Проверка отмены этой брони](booking-history-cancellation-verification.md#отмена-брони-в-postgresql)

Повторный прогон в отдельной базе PostgreSQL подтвердил те же статусы, совпадение всех полей GET и POST с SQL и сохранение записи после перезапуска. В профиле `memory` команда `./mvnw -o -Dspring.profiles.active=memory verify` выполнила 14 тестов без падений, ошибок и пропусков.
