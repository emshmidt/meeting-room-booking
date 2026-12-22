# Meeting Room Booking API

Проект REST API для бронирования переговорных комнат с часовыми слотами. Контракт предусматривает поиск свободных слотов, создание и отмену броней с сохранением истории, а также добавление комнат и слотов администраторами.

На Spring Boot с Spring Web MVC и Validation реализованы восемь операций API. Пользователи могут просматривать комнаты, искать слоты, создавать и читать брони, смотреть свою историю и отменять бронирования. Администраторы также создают комнаты и часовые слоты. Контракт доступен через OpenAPI и Swagger UI. Приложение поддерживает хранение в памяти и постоянное хранение в PostgreSQL.

## Что добавлено

- Доменная модель: `Room`, `User`, `TimeSlot`, `Booking`, роли `USER`/`ADMIN` и статусы `ACTIVE`/`CANCELLED`.
- In-memory репозитории с синхронизированным доступом, проверкой повторных UUID и возвратом неизменяемых снимков данных.
- Демонстрационные данные загружаются через `DemoDataInitializer` в профиле `memory` или через миграцию Flyway V2 в профилях `postgres,postgres-dev`.
- Профиль `memory` для запуска в памяти и штатных тестов. Профиль `postgres` подключает JPA-репозитории, JDBC и миграции Flyway для всех восьми операций API.
- UTC `Clock` и `CurrentUserProvider` с выбором демонстрационного пользователя через конфигурацию сервера.
- `RoomController`, `RoomService`, `RoomResponse` и `PageResponse<T>`: GET комнат с фильтром вместимости, сортировкой, пагинацией и отклонением неверных параметров с HTTP 400.
- `CreateRoomRequest` и POST комнат: роль ADMIN, проверки полей до сохранения, серверный UUID и ответ 201; предметные ошибки отдельно переводятся в 400/403.
- `SlotController`, `SlotService`, `CreateSlotRequest` и `SlotResponse`: создание часовых слотов ADMIN с проверкой дубликатов, поиск по периоду и доступности, сортировка и пагинация.
- `BookingController`, `BookingService`, `CreateBookingRequest` и `BookingResponse` поддерживают создание ACTIVE-брони будущего свободного слота с ответом 201 и Location. `BookingServiceTest` проверяет конфликт повторного запроса и сохранность первой записи.
- `GET /api/v1/bookings/{id}` доступен владельцу или ADMIN. `GET /api/v1/bookings` возвращает собственную историю, а `DELETE /api/v1/bookings/{id}` отменяет бронь с сохранением записи.
- Unit-тест `RoomServiceTest`, проверяющий фильтр, оба ключа сортировки, страницы, общий счётчик и большое смещение.

## Сборка, запуск и тесты

### Требования и профили

| Компонент | Версия |
|---|---|
| JDK | 21 |
| Spring Boot | 4.1.2 |
| springdoc OpenAPI | 3.2.0 |
| Maven | 3.10.0 через Maven Wrapper 3.3.4 |
| PostgreSQL для профиля `postgres` | Проверено на 18.7 |

Выполняйте команды из корня репозитория. При первой сборке нужен доступ к репозиторию зависимостей.

| Профиль | Хранилище и начальные данные |
|---|---|
| `memory` (по умолчанию) | Данные в памяти. При каждом запуске загружаются 4 комнаты, 3 пользователя, 8 слотов и 6 броней. |
| `postgres` | Данные в PostgreSQL. Flyway применяет V1 и V3, Hibernate проверяет схему. Для запросов от демонстрационного пользователя в БД должна быть его запись. |
| `postgres,postgres-dev` | Flyway применяет V1–V3 к новой БД. V2 один раз загружает демонстрационные данные. При перезапуске с тем же JDBC URL записи сохраняются. |

### Сборка и запуск в памяти

```bash
./mvnw -v
./mvnw clean package

java -jar target/meeting-room-booking-0.0.1-SNAPSHOT.jar \
  --spring.profiles.active=memory --app.demo-user=anna
```

`clean package` запускает быстрые тесты и собирает исполняемый JAR. Отчёты Surefire сохраняются в `target/surefire-reports`.

### Запуск с PostgreSQL

Запустите локальный PostgreSQL и создайте отдельную пустую БД через `createdb` или SQL-клиент. В примере имя локальной роли совпадает с системным именем. Укажите свою роль в `SPRING_DATASOURCE_USERNAME`. Для подключения с паролем задайте `SPRING_DATASOURCE_PASSWORD` в окружении.

```bash
export BOOKING_DATABASE=booking_app_local
export SPRING_DATASOURCE_USERNAME="$(id -un)"
export SPRING_DATASOURCE_URL="jdbc:postgresql://localhost:5432/$BOOKING_DATABASE"

createdb -h localhost -p 5432 -U "$SPRING_DATASOURCE_USERNAME" "$BOOKING_DATABASE"
```

Выполните `createdb` при первом запуске. Для следующих запусков используйте те же параметры подключения и JAR из сборки выше.

```bash
java -jar target/meeting-room-booking-0.0.1-SNAPSHOT.jar \
  --spring.profiles.active=postgres,postgres-dev --app.demo-user=anna
```

По умолчанию сервер слушает порт `8080`. Для второго экземпляра укажите `--server.port=8081`. Параметр `--app.demo-user` задаёт пользователя при старте JVM. Значения `anna` и `boris` используют роль USER, `vera` — ADMIN. При смене пользователя с тем же JDBC URL приложение работает с теми же данными. [Подключение PostgreSQL и Flyway](docs/postgresql-setup.md)

### Интеграционные тесты PostgreSQL

Для полного набора запустите Docker и проверьте доступность Docker Engine командой `docker info`. Testcontainers запускает образ `postgres:18.7` и создаёт БД `booking_it` на автоматически выделенном порту. С профилем `postgres` Flyway применяет V1 и V3 к пустой схеме.

```bash
./mvnw test
./mvnw -Dit.test=PostgresMigrationIT verify
./mvnw verify
./mvnw clean verify
```

`test` запускает быстрый набор через Surefire и работает при выключенном Docker. `verify` запускает быстрый набор и интеграционные тесты через Failsafe. Параметр `-Dit.test=PostgresMigrationIT` ограничивает набор Failsafe проверкой миграций. `clean verify` удаляет `target` перед сборкой и создаёт свежие отчёты. Отчёты Surefire и Failsafe находятся в `target/surefire-reports` и `target/failsafe-reports` соответственно.

#### Результаты проверки

| Команда | Surefire | Failsafe |
| --- | ---: | ---: |
| `./mvnw -Dit.test=PostgresMigrationIT verify` | 19 | 1 |
| `./mvnw verify` | 19 | 4 |
| `./mvnw clean verify` | 19 | 4 |

Во всех трёх прогонах зафиксировано 0 падений, 0 ошибок и 0 пропусков. Полные прогоны включили проверку миграций и три сценария записи брони — фиксацию, откат и конфликт второй активной брони. [PostgresMigrationIT](src/test/java/com/learning/booking/PostgresMigrationIT.java) · [BookingPersistenceIT](src/test/java/com/learning/booking/BookingPersistenceIT.java)

#### Проверка одной активной брони на слот

PostgreSQL отклонил вторую вставку со статусом `ACTIVE` и вернул SQLSTATE `23505` по индексу `bookings_one_active_per_slot_idx`. После отката транзакции второй вставки тест передал UUID слота в запрос через `JdbcTemplate`.

```sql
SELECT count(*) FILTER (WHERE status = 'ACTIVE') AS active_count
FROM public.bookings
WHERE slot_id = ?;
```

Запрос вернул `active_count = 1`. UUID единственной активной записи совпал с UUID первой брони. При отдельной HTTP-проверке повторный `POST /api/v1/bookings` вернул `409 SLOT_ALREADY_BOOKED`. [Результаты HTTP-проверки](docs/postgresql-verification.md#http-приёмка)

#### Проверки на локальной PostgreSQL

Для ручного запуска smoke-тестов используйте отдельную локальную БД. Задайте её имя в `BOOKING_EXPECTED_DATABASE` и укажите параметры подключения.

```bash
export BOOKING_EXPECTED_DATABASE=booking_app_test
export SPRING_DATASOURCE_URL="jdbc:postgresql://localhost:5432/$BOOKING_EXPECTED_DATABASE"
export SPRING_DATASOURCE_USERNAME="$(id -un)"

createdb -h localhost -p 5432 -U "$SPRING_DATASOURCE_USERNAME" "$BOOKING_EXPECTED_DATABASE"

./mvnw -Dtest=PostgresMigrationSmoke \
  -Dspring.profiles.active=postgres,postgres-dev test
./mvnw -Dtest=BookingRollbackSmoke test
./mvnw -Dtest=BookingTimeBoundarySmoke,BookingAdminTimeBoundarySmoke test
./mvnw -Dtest=BookingPersistenceAcceptanceSmoke test
```

Для `BookingRollbackSmoke` нужны свободные слоты из V2. Прогон с фиксацией сохраняет бронь на слоте `…0006`. Перед тестами с фиксированным `Clock` загрузите данные временной границы, а перед `BookingPersistenceAcceptanceSmoke` — отдельный слот Luna. [Проверка фиксации и отката](docs/jpa-transactions.md#проверка-фиксации-и-отката-брони) · [Данные для фиксированного Clock](docs/jpa-transactions.md#проверка-границы-startsat) · [Подготовка слота Luna и проверка истории](docs/build-verification.md#запуск-bookingpersistenceacceptancesmoke) · [Проверка оптимистической блокировки](docs/jpa-transactions.md#проверка-конфликта-version)

### HTTP-проверка и документация API

После запуска с демонстрационными данными запросите первую страницу комнат вместимостью от восьми человек.

```bash
curl -i 'http://localhost:8080/api/v1/rooms?minCapacity=8&size=2'
```

На исходном наборе ожидается `200 OK`, в `items` идут Vega и Sirius, `totalElements=3`. Для проверки бронирования найдите свободный будущий слот, отправьте `POST /api/v1/bookings` с его UUID и прочитайте бронь по `Location` из ответа `201`. [Swagger UI](http://localhost:8080/swagger-ui/index.html) · [OpenAPI](http://localhost:8080/v3/api-docs) · [Контракт API](docs/api-contract.md)

Результаты и команды повторного запуска приведены в отчётах. [Приёмка PostgreSQL](docs/postgresql-verification.md) · [HTTP-проверки](docs/api-verification.md#приёмка-rest-api-на-postgresql) · [Сборка, тесты и Swagger](docs/build-verification.md)

### Как проходит запрос бронирования

Spring MVC читает JSON и валидирует `CreateBookingRequest`. `BookingController` передаёт запрос в `BookingService`, который проверяет слот и сохраняет бронь через `BookingRepository`. Контроллер возвращает `BookingResponse` со статусом `201` и заголовком `Location`. `ApiExceptionHandler` формирует JSON-ответ при ошибке.

### Сохранённые результаты на 28 октября 2026 года

- В `target/surefire-reports` сохранён отчёт `MeetingRoomBookingApplicationTests`: выполнен 1 тест, ошибок — 0, неуспешных — 0, пропущенных — 0. Это тест загрузки контекста, не проверка HTTP endpoint.
- В `target` присутствует исполняемый JAR `meeting-room-booking-0.0.1-SNAPSHOT.jar`.
- Ручной запуск через `./mvnw spring-boot:run` подтверждён логами `Starting MeetingRoomBookingApplication` и `Tomcat initialized with port 8080`. GET `/api/v1/rooms` вернул HTTP 404 с JSON-телом; после проверки приложение остановлено.
- Ручной запуск через `java -jar target/meeting-room-booking-0.0.1-SNAPSHOT.jar` также проверен: тот же GET вернул HTTP 404 с JSON-телом; после проверки приложение остановлено.

Результаты ручных HTTP-проверок:

| Способ запуска | Время ответа 28 октября 2026 года, Москва (UTC+3) | Фактический результат |
|---|---|---|
| Maven, `spring-boot:run` | 18:32:39 | `HTTP/1.1 404`, `Content-Type: application/json` |
| Исполняемый JAR | 18:34:58 | `HTTP/1.1 404`, `Content-Type: application/json` |

В обоих ответах тело содержало `status: 404`, `error: "Not Found"` и `path: "/api/v1/rooms"`. Поле `timestamp` соответственно: `2026-10-28T15:32:39.318Z` и `2026-10-28T15:34:58.137Z` (UTC).

Каталог `target/` исключён из Git. Отчёты и JAR создаются локально при сборке.

### Проверка начальных данных — 29 октября 2026 года

29 октября 2026: проверен запуск DemoDataInitializer. Загружены 4 комнаты, 3 пользователя, 8 слотов и 6 броней, пользователь Anna.

В Java seed поле `createdAt` всех шести начальных броней имеет фиксированное демонстрационное значение `2026-10-01T09:01:00Z`. Оно не воспроизводит фактическое время SQL-вставок. Одинаковые значения допустимы: при сортировке истории `createdAt DESC, id DESC` дополнительный порядок по `id` обеспечивает однозначный результат.

### HTTP-проверка списка комнат — 5 ноября 2026 года

На исходном Java seed вручную проверен `GET /api/v1/rooms`: фильтрация, сортировка, пагинация, сериализация и отклонение неверных параметров. Полученные ответы соответствуют контракту успешного ответа и правилам входных параметров.

Базовый адрес — `http://localhost:8080/api/v1/rooms`. Все ответы имеют `Content-Type: application/json`. В таблице время приведено для Москвы (UTC+3); заголовки Date исходных ответов используют GMT/UTC.

| Параметры GET | Время, Москва | HTTP | Фактическое содержимое ответа |
|---|---|---|---|
| Без параметров | 13:25:53 | 200 | Orion, Vega, Sirius, Luna; `page=0`, `size=20`, `totalElements=4` |
| `?minCapacity=8&page=0&size=2` | 13:26:11 | 200 | Vega, Sirius; `page=0`, `size=2`, `totalElements=3` |
| `?minCapacity=8&page=1&size=2` | 13:26:52 | 200 | Luna; `page=1`, `size=2`, `totalElements=3` |
| `?minCapacity=8&page=2&size=2` | 13:27:29 | 200 | `items=[]`, `page=2`, `size=2`, `totalElements=3` |
| `?minCapacity=13` | 13:27:59 | 200 | `items=[]`, `page=0`, `size=20`, `totalElements=0` |
| `?page=2147483647&size=100` | 13:28:33 | 200 | `items=[]`, `page=2147483647`, `size=100`, `totalElements=4`; большое смещение обработано без переполнения |
| `?page=-1` | 13:29:03 | 400 | `status=400`, `error="Bad Request"`, `path="/api/v1/rooms"` |
| `?size=0` | 13:29:40 | 400 | `status=400`, `error="Bad Request"`, `path="/api/v1/rooms"` |
| `?size=101` | 13:29:59 | 400 | `status=400`, `error="Bad Request"`, `path="/api/v1/rooms"` |
| `?minCapacity=0` | 13:30:26 | 400 | `status=400`, `error="Bad Request"`, `path="/api/v1/rooms"` |
| `?page=abc` | 13:30:53 | 400 | `status=400`, `error="Bad Request"`, `path="/api/v1/rooms"`; неверный тип параметра отклонён |

Все 11 проверок пройдены. Фильтр включает комнаты с вместимостью ровно 8; Vega и Sirius возвращаются в порядке их id. На второй странице один элемент, но `size` остаётся равным 2. На странице за концом `totalElements` сохраняется равным 3; отсутствие подходящих комнат даёт 0. Пустые результаты возвращаются с HTTP 200.

В успешных ответах присутствуют все пять полей комнаты: `id`, `name`, `capacity`, `hasProjector`, `description`. UUID сериализованы строками, `items` — массивом. У Vega `description` равен пустой строке, у Orion и Luna — null; поле не пропущено.

Фактический ответ для `?minCapacity=8&page=1&size=2`:

```json
{
  "items": [
    {
      "id": "00000000-0000-0000-0000-000000000004",
      "name": "Luna",
      "capacity": 12,
      "hasProjector": false,
      "description": null
    }
  ],
  "page": 1,
  "size": 2,
  "totalElements": 3
}
```

В этом прогоне для неверных параметров использовалось стандартное тело ошибки Spring Boot. Например, ответ на `?page=-1`:

```json
{
  "timestamp": "2026-11-05T10:29:03.226Z",
  "status": 400,
  "error": "Bad Request",
  "path": "/api/v1/rooms"
}
```

Актуальный формат ошибок `code`, `message`, `fieldErrors` описан в [контракте API](docs/api-contract.md#таблица-ошибок).

### Автоматические тесты — 5 ноября 2026 года

Сохранённые отчёты Surefire подтверждают успешное выполнение двух тестов:

| Тест | Что проверяет | Результат |
|---|---|---|
| `MeetingRoomBookingApplicationTests.contextLoads` | Загрузка Spring-контекста | 1 тест, 0 падений, 0 ошибок, 0 пропусков |
| `RoomServiceTest.shouldFilterSortAndPaginateRoomsKeepingTotalCount` | Фильтрация, сортировка и пагинация комнат | 1 тест, 0 падений, 0 ошибок, 0 пропусков |

Общий результат: `Tests run: 2, Failures: 0, Errors: 0, Skipped: 0`.

`RoomServiceTest` выполняется без Spring-контекста. Тестовый репозиторий возвращает фиксированный список `Luna → Sirius → Orion → Vega`, поэтому проверка не зависит от порядка обхода HashMap. Проверяются точные UUID и порядок элементов первой и второй страниц, `totalElements=3`, сохранение запрошенных page/size, пустая страница за концом и смещение для `page=Integer.MAX_VALUE`, `size=100`.

### Проверка пересобранного JAR — 5 ноября 2026 года

После пересборки запущен исполняемый артефакт:

```bash
java -jar target/meeting-room-booking-0.0.1-SNAPSHOT.jar
```

Выполнен запрос:

```bash
curl -i 'http://localhost:8080/api/v1/rooms?minCapacity=8&page=0&size=2'
```

Получен HTTP 200 с `Content-Type: application/json`, `Content-Length: 285`. Заголовок Date: `Thu, 05 Nov 2026 11:59:34 GMT` — 14:59:34 по Москве (UTC+3).

```json
{
  "items": [
    {
      "id": "00000000-0000-0000-0000-000000000002",
      "name": "Vega",
      "capacity": 8,
      "hasProjector": false,
      "description": ""
    },
    {
      "id": "00000000-0000-0000-0000-000000000003",
      "name": "Sirius",
      "capacity": 8,
      "hasProjector": true,
      "description": "Near the window"
    }
  ],
  "page": 0,
  "size": 2,
  "totalElements": 3
}
```

Подтверждена работа фильтрованного GET комнат из пересобранного JAR: Vega и Sirius возвращаются в правильном порядке, общий счётчик равен 3.

### Проверка создания комнаты — 12 ноября 2026 года

Реализован `POST /api/v1/rooms`: текущий пользователь определяется серверным CurrentUserProvider; создавать комнату может ADMIN. Входной DTO отделён от модели и ответа. Сервис проверяет обязательные поля, положительную вместимость и имя после удаления краевых пробелов, создаёт UUID и сохраняет комнату. `hasProjector=false` допустим; пустое описание сохраняется.

Ручная HTTP-проверка подтвердила 201 с Atlas и её появление в GET (`totalElements=5`), четыре отказа 400 без лишних записей и отказ 403 для Anna с сохранением исходных четырёх комнат после перезапуска. Проверка выполнена до выделения InvalidRoomDataException; после этого изменения проверены исходники и выполнены Maven-тесты. Повторный HTTP-прогон не проводился.

`./mvnw test` завершён 12.11.2026 в 12:49:19 по Москве (UTC+3): BUILD SUCCESS; tests=2, failures=0, errors=0, skipped=0. Проверяются загрузка Spring-контекста и фильтрация, сортировка и пагинация RoomService. Отдельных автоматических тестов POST нет.

Запросы и последовательность смены demo-user: [requests/rooms.http](requests/rooms.http). Фактические HTTP-ответы, результаты тестов, условия воспроизведения и текущие ограничения: [docs/room-creation-verification.md](docs/room-creation-verification.md). POST возвращает ошибки 400/403 с пустым телом; единый формат ошибок и полная строгая валидация не реализованы.

### Проверка создания и поиска слотов — 12 ноября 2026 года

Реализованы `POST /api/v1/rooms/{roomId}/slots` и `GET /api/v1/rooms/{roomId}/slots`. Создание разрешено ADMIN, требует существующей комнаты, начала в целый час UTC и длительности 60 минут. Проверка дубликата `(roomId, startsAt)` и сохранение защищены общим монитором SlotService. Разные смещения одного момента нормализуются в Instant.

GET применяет период `[from, to)` по началу слота, availableOnly, порядок startsAt ASC/id ASC и пагинацию. Доступность вычисляется из строго будущего начала и отсутствия ACTIVE; один now и снимок броней используются для всего запроса. totalElements считается до ограничения страницы.

Ручные HTTP-проверки подтвердили 201 при создании, 409 для дубликатов, поиск занятых и доступных слотов, вторую страницу с прежним totalElements, 400 для неверных времени/периода и 403 для USER. После конфликта Orion GET показал одну исходную запись. Запрос с 404 одновременно содержал неизвестную комнату и обратный период; отсутствие комнаты проверяется первым.

Сохранённые отчёты Surefire от 12.11.2026 16:53:02, Москва UTC+3: tests=2, failures=0, errors=0, skipped=0. Это тесты контекста и RoomService; отдельного автоматического покрытия слотов нет. Maven и HTTP при оформлении отчёта повторно не запускались.

Запросы: [requests/slots.http](requests/slots.http). Фактические ответы, условия воспроизведения, сопоставление с NOT EXISTS и текущие ограничения: [docs/slot-verification.md](docs/slot-verification.md).

### Проверка создания брони (13.11.2026)

`POST /api/v1/bookings` создаёт ACTIVE-бронь будущего свободного слота и возвращает `201` с BookingResponse и Location. Владелец и время создания определяются на сервере. Проверка занятости и сохранение выполняются под одним монитором BookingService.

В одном запуске от Anna подтверждены исходная доступность слота Orion, успешное создание, совпадение UUID в Location и теле, конфликт `409` при повторе и переход слота в `available=false`. С фильтром availableOnly=true страница после бронирования пуста. Неверный slotId возвращает `400`, корректный UUID отсутствующего слота возвращает `404`.

`./mvnw package` завершился успешно. Тестов: 3, падений: 0, ошибок: 0, пропусков: 0. BookingServiceTest подтверждает сохранность первой записи после повторной попытки.

Запросы сохранены в [requests/bookings.http](requests/bookings.http), фактические ответы и условия воспроизведения в [docs/booking-creation-verification.md](docs/booking-creation-verification.md).

### Проверка чтения брони (13.11.2026)

`GET /api/v1/bookings/{id}` возвращает `200` с `BookingResponse` владельцу или ADMIN. Право чтения проверяется в сервисе до загрузки связанного слота. POST и GET используют общее преобразование в DTO.

Ручная HTTP-проверка подтвердила цепочку `201 → Location → 200` с совпадением всех восьми полей, `400` для неверного UUID и `404` для неизвестного UUID. Исходная бронь Anna возвращает `200` для Anna и Vera и `403` для Boris. Успешный ответ для Vera сохраняет `userId` Anna. Отменённая бронь возвращается с `200` и статусом `CANCELLED`.

В отчётах Surefire от 13.11.2026 18:09:04 по Москве три теста без падений и ошибок. Запросы сохранены в [requests/bookings.http](requests/bookings.http), фактические ответы и условия запуска описаны в [docs/booking-read-verification.md](docs/booking-read-verification.md).

### Проверка истории и отмены бронирований (17.11.2026)

Добавлены `GET /api/v1/bookings` с фильтром текущего пользователя, статусом и страницами, а также `DELETE /api/v1/bookings/{id}` с проверкой доступа и времени. Отмена обновляет статус с сохранением записи, повтор даёт 204 с пустым телом. Создание и отмена используют общий монитор экземпляра BookingService.

Полученные HTTP-ответы подтвердили историю Anna, пустую собственную историю ADMIN, отказы 400 для четырёх неверных параметров, повтор отмены, новую бронь освобождённого слота, сохранение обеих записей в истории, конфликт 409, отказ Boris 403, отмену Vera 204 и неизвестный UUID 404. Surefire подтверждает 6 тестов без падений, ошибок и пропусков. Пользователь сообщил `BUILD SUCCESS` для `./mvnw clean verify`.

Замечания исправлены — в enum, сервисе, Java seed и тестах используется `CANCELLED`, а проверка чужой отменённой брони задаёт часы `2030-01-14T11:00:00Z` после начала слота в `10:00Z`. Повторный `./mvnw -o clean verify` завершился `BUILD SUCCESS` 17.11.2026 в 14:13:23 по Москве; все 6 тестов прошли.

Запросы и условия запуска добавлены в [requests/bookings.http](requests/bookings.http). Все фактические результаты, времена, UUID и проверка тестов сохранены в [отчёте о проверке истории и отмены](docs/booking-history-cancellation-verification.md).

### Проверка валидации запросов (17.11.2026)

Результаты проверки обязательных полей, границ значений и длительности слота сохранены в [отчёте о валидации тела запроса](docs/request-validation-verification.md).

Результаты проверки пагинации, фильтров, дат и UUID в пути приведены в [отчёте о параметрах URL](docs/url-parameters-verification.md).

### Проверка десериализации JSON (18.11.2026)

Проверены типы и форматы значений в телах запросов, отказ для неизвестных полей и сериализация времени в UTC. В [отчёте о десериализации JSON](docs/json-deserialization-verification.md) сохранены сценарии и причины двух ошибок чтения тела.

## Границы первой версии

- Слот длится 60 минут и начинается в целый час UTC; интервал считается полуоткрытым: `[start, end)`.
- Пара `(room_id, starts_at)` уникальна. Вместе с длительностью и выравниванием это исключает пересечения слотов одной комнаты.
- У слота может быть не более одной ACTIVE-брони; CANCELLED-записи сохраняются в истории. Правило ACTIVE обеспечивает частичный уникальный индекс `bookings_one_active_per_slot_idx`.
- Бронирование и отмена активной брони разрешены до начала слота. Отменять может владелец или ADMIN; повтор уже успешной отмены не изменяет данные.
- Все восемь маршрутов поддерживаются в профилях `memory` и `postgres`. В PostgreSQL частичный уникальный индекс защищает создание брони при работе нескольких экземпляров API, а отмена выполняется в транзакции с блокировкой строки. [Границы транзакций и конкурентные запросы](docs/jpa-transactions.md)

## Ручные SQL-сценарии

Ниже приведено окружение сохранённого прогона SQL-сценариев. При запуске REST API схему создаёт Flyway. [Настройка PostgreSQL для API](docs/postgresql-setup.md)

| Параметр | Значение |
|---|---|
| Сервер | Локальная PostgreSQL, запускаемая через Postgres.app |
| Host | `localhost` |
| Port | `5432` |
| Пользователь | `emiliashmidt` |
| Основная БД | `booking_training` |
| Проверочная БД | `booking_training_day5_check` |
| Основная схема | `public` |

Пароли в документации не хранятся. Параметры относятся к локальному окружению; на другом компьютере имя пользователя и настройки доступа могут отличаться.

## Восстановление исходного набора

Последовательность предназначена для **новой пустой проверочной БД**. Перед запуском проверить имя текущей БД; существующую рабочую БД очищать не требуется. SQL-файлы можно открывать в клиенте или выполнять их содержимое в подключённой к нужной БД SQL-консоли.

1. Создать `booking_training_day5_check` и подключиться к ней. Если она уже содержит таблицы после проверки, установочные файлы повторно целиком не запускать; для нового восстановления выбрать другую пустую БД.
2. Выполнить [01-schema.sql](sql/01-schema.sql), затем [02-seed.sql](sql/02-seed.sql). На этом этапе создано пять комнат.
3. Из [03-queries.sql](sql/03-queries.sql) выполнить только удаление временной комнаты с UUID `00000000-0000-0000-0000-000000000005`. Должны остаться четыре комнаты.
4. Выполнить [04-day-2-schema.sql](sql/04-day-2-schema.sql), затем [05-day-2-seed.sql](sql/05-day-2-seed.sql).
5. В [14-day-4-active-booking-index.sql](sql/14-day-4-active-booking-index.sql) проверить отсутствие нескольких ACTIVE на слот и существующие индексы. При отсутствии нужного индекса выполнить блок его создания; затем проверить определение через `pg_indexes`.
6. Сверить количества строк, свободные слоты, отчёт комнат и историю Anna с результатами ниже.

Файлы 7, 10, 11 и 13 относятся к экспериментам и не входят в эту установочную последовательность. Обычные контрольные запросы можно выполнять отдельными блоками из файлов 6, 8 и 9. Основные таблицы находятся в `public`; `day4_lab` содержит отдельные таблицы для опытов с транзакциями и гонкой. Их строки не входят в количества исходного набора.

## Результаты проверки

В [отчёте о проверке SQL-сценариев](docs/sql-verification.md) указана проверочная БД `booking_training_day5_check` и сохранены результаты:

| Проверка исходного состояния | Результат |
|---|---|
| Количества строк | `rooms=4`, `users=3`, `time_slots=8`, `bookings=6` |
| Слоты без ACTIVE | UUID, оканчивающиеся на `002`, `005`, `006`, `007`, `008` |
| ACTIVE по комнатам | Orion — 2, Vega — 1, Sirius — 0, Luna — 0 |
| История Anna | Три брони: одна ACTIVE и две CANCELLED; порядок `created_at DESC, id DESC` |
| Слоты с несколькими ACTIVE | 0 строк |
| Защита ACTIVE | Уникальный индекс по `public.bookings(slot_id)` с условием `status = 'ACTIVE'` |

SQL-отчёт описывает успешную бронь, конфликт второй ACTIVE, отмену, повторное бронирование и отказ при неверных данных. Количества выше относятся к исходному набору до изменений в сценариях. Фактические ответы запущенного сервиса приведены в [отчёте о проверке API](docs/api-verification.md).

## Следующие задачи

- Расширить проверки REST API с MockMvc и проверки сервисов с Mockito.
- Реализовать регистрацию, вход и проверку ролей через Spring Security.

## Карта материалов

### Проектирование

| Материал | Назначение |
|---|---|
| [Предметная область](docs/domain.md) | Сценарии, роли USER/ADMIN, статусы ACTIVE/CANCELLED, правила времени и отмены |
| [Схема данных](docs/schema.md) | ER-диаграмма, словарь полей, связи, ограничения и решения по индексам |
| [Контракт API](docs/api-contract.md) | Восемь операций API, DTO, параметры страниц, ошибки, права и примеры HTTP-обмена |

### Подготовка исходной БД

Эти материалы описывают создание и наполнение основных таблиц `public`. Они отличаются от экспериментов с намеренными ошибками и двумя соединениями.

| Материал | Назначение и место в подготовке |
|---|---|
| [01-schema.sql](sql/01-schema.sql) | Создание таблицы `rooms` |
| [02-seed.sql](sql/02-seed.sql) | Исходные пять комнат, включая временную тестовую комнату |
| [03-queries.sql](sql/03-queries.sql) | Операции с комнатами; для восстановления итогового набора используется только удаление временной комнаты с UUID `00000000-0000-0000-0000-000000000005` |
| [04-day-2-schema.sql](sql/04-day-2-schema.sql) | Ограничение положительной вместимости, таблицы `users`, `time_slots`, `bookings`, связи и ограничения слотов |
| [05-day-2-seed.sql](sql/05-day-2-seed.sql) | Пользователи, слоты, активные и отменённые брони |
| [14-day-4-active-booking-index.sql](sql/14-day-4-active-booking-index.sql) | Проверки существующих данных и индексов; создание частичного уникального индекса единственной ACTIVE-брони на слот |

Исходный набор: **4 комнаты, 3 пользователя, 8 слотов и 6 броней**. Восстановление и контрольные результаты зафиксированы в [отчёте о проверке SQL-сценариев](docs/sql-verification.md).

### Контрольные SQL-запросы

| Материал | Темы |
|---|---|
| [03-queries.sql](sql/03-queries.sql) | SELECT, фильтры, NULL, сортировка, LIMIT/OFFSET, UPDATE и DELETE тестовой комнаты |
| [06-day-2-joins.sql](sql/06-day-2-joins.sql) | INNER/LEFT JOIN, связанные данные брони, отсутствующие связи, различие фильтра в ON и WHERE |
| [08-day-3-reports.sql](sql/08-day-3-reports.sql) | COUNT/SUM/AVG/MIN/MAX, COALESCE, группировка, HAVING и отчёты с нулевыми значениями |
| [09-day-3-subqueries.sql](sql/09-day-3-subqueries.sql) | Подзапрос, связанный NOT EXISTS, CTE и оконная нумерация броней |

### Проверки ограничений и конкурентного доступа

| Материал | Назначение | Как читать или выполнять |
|---|---|---|
| [07-day-2-constraint-checks.sql](sql/07-day-2-constraint-checks.sql) | Проверки отказов FK, UNIQUE, NOT NULL и CHECK | По отдельным случаям; ошибки ожидаемы, это не установочный скрипт |
| [10-day-3-index-lab.sql](sql/10-day-3-index-lab.sql) | Опыт с индексом и EXPLAIN на временной таблице | В одном соединении; временная таблица принадлежит этому соединению |
| [Планы запросов](docs/query-plans.md) | Запросы, планы выполнения, условия замеров и объяснение индексов | Результаты проверки планов выполнения |
| [11-day-4-transactions.sql](sql/11-day-4-transactions.sql) | COMMIT/ROLLBACK, ошибка транзакции, изоляция и блокировки | Блоками в независимых соединениях A/B по комментариям |
| [13-day-4-booking-race.sql](sql/13-day-4-booking-race.sql) | Гонка без защиты, частичный индекс, отмена и повторная бронь | Блоками A/B; используется отдельная таблица `day4_lab.bookings_race` |
| [Заметки о транзакциях](docs/transactions.md) | Объяснение видимости изменений, ожидания и защиты бронирования | Результаты проверки транзакций и блокировок |

Изоляция включена в файл 11; отдельного файла 12 нет. Строки экспериментальной схемы `day4_lab` учитываются отдельно от исходного набора `public`. После ожидаемой ошибки внутри явной транзакции перед продолжением нужен ROLLBACK.

### HTTP, Maven и отчёты

| Материал | Назначение |
|---|---|
| [Приёмочная проверка REST API](docs/api-verification.md) | Результаты сборки, запуска JAR и ручных HTTP-проверок |
| [HTTP и JSON](docs/http-basics.md) | HTTP-запросы через curl, контракт создания брони и поведение повторных запросов |
| [Maven](docs/maven-notes.md) | POM FinanceTracker, дерево зависимостей, effective POM, результаты сборки и выводы |
| [Общие заметки](notes.md) | Параметры локального подключения, история выполнения файлов и сведения об исходном наборе |
| [Отчёт о проверке SQL-сценариев](docs/sql-verification.md) | Результаты восстановления исходного набора и проверки пяти сквозных сценариев |

## Указатель 25 показательных SQL-примеров

В таблице указаны существующие примеры и ориентиры для поиска внутри файлов. SQL здесь не дублируется. Наличие примера не означает, что его нужно повторно выполнить при подготовке БД. Примеры INSERT/UPDATE/DELETE изменяют данные.

| № | Пример | Где искать |
|---|---|---|
| 1 | INSERT комнат — создание исходных данных | [02-seed.sql](sql/02-seed.sql): вставка пяти комнат |
| 2 | SELECT всех столбцов и строк | [03-queries.sql](sql/03-queries.sql): первый запрос |
| 3 | Фильтр вместимости `capacity >= 8` | [03-queries.sql](sql/03-queries.sql): название и вместимость комнат минимум на восемь человек |
| 4 | Поиск по началу названия через LIKE | [03-queries.sql](sql/03-queries.sql): название начинается с O |
| 5 | Составное условие AND/OR | [03-queries.sql](sql/03-queries.sql): вместимость, проектор или Orion |
| 6 | Отсутствующее описание через IS NULL | [03-queries.sql](sql/03-queries.sql): комнаты без описания |
| 7 | Пустая строка в сравнении с NULL | [03-queries.sql](sql/03-queries.sql): описание равно пустой строке |
| 8 | Устойчивая сортировка по вместимости и id | [03-queries.sql](sql/03-queries.sql): ORDER BY capacity, id |
| 9 | Страницы через LIMIT/OFFSET | [03-queries.sql](sql/03-queries.sql): страницы размером две строки |
| 10 | UPDATE конкретной тестовой комнаты | [03-queries.sql](sql/03-queries.sql): изменение её вместимости |
| 11 | DELETE конкретной тестовой комнаты | [03-queries.sql](sql/03-queries.sql): удаление с проверкой до и после |
| 12 | INNER JOIN четырёх таблиц | [06-day-2-joins.sql](sql/06-day-2-joins.sql): данные каждой брони, пользователя, комнаты и слота |
| 13 | Связанные данные с фильтром пользователя | [06-day-2-joins.sql](sql/06-day-2-joins.sql): брони Anna, включая отменённые |
| 14 | INNER JOIN комнат и слотов | [06-day-2-joins.sql](sql/06-day-2-joins.sql): существующие слоты с данными комнаты |
| 15 | LEFT JOIN с сохранением комнаты без слотов | [06-day-2-joins.sql](sql/06-day-2-joins.sql): все комнаты, включая Luna |
| 16 | Поиск пользователей без броней | [06-day-2-joins.sql](sql/06-day-2-joins.sql): LEFT JOIN и проверка b.id IS NULL |
| 17 | Фильтр ACTIVE в ON с сохранением пользователей | [06-day-2-joins.sql](sql/06-day-2-joins.sql): версия А; рядом сравнение с фильтром в WHERE |
| 18 | SUM/AVG/MIN/MAX вместимости | [08-day-3-reports.sql](sql/08-day-3-reports.sql): четыре показателя по всем комнатам |
| 19 | Агрегаты пустого набора и COALESCE | [08-day-3-reports.sql](sql/08-day-3-reports.sql): вместимость больше 100 |
| 20 | Подсчёт ACTIVE для всех комнат, включая нули | [08-day-3-reports.sql](sql/08-day-3-reports.sql): LEFT JOIN и COUNT(b.id) |
| 21 | Отбор групп через HAVING | [08-day-3-reports.sql](sql/08-day-3-reports.sql): комнаты с количеством ACTIVE больше одной |
| 22 | Скалярный подзапрос | [09-day-3-subqueries.sql](sql/09-day-3-subqueries.sql): вместимость выше средней |
| 23 | Связанный NOT EXISTS | [09-day-3-subqueries.sql](sql/09-day-3-subqueries.sql): слоты без ACTIVE-брони |
| 24 | CTE с последующим фильтром | [09-day-3-subqueries.sql](sql/09-day-3-subqueries.sql): пользователи с количеством ACTIVE больше одной |
| 25 | Оконная функция ROW_NUMBER и внешний отбор | [09-day-3-subqueries.sql](sql/09-day-3-subqueries.sql): последняя созданная бронь каждого пользователя |
