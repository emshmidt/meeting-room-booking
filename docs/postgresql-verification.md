# Проверка интеграции PostgreSQL

Проверки выполнены на PostgreSQL `18.7` с профилями `postgres,postgres-dev`. База `booking_app_acceptance` использовалась для HTTP-приёмки, проверки перезапуска и Swagger. База `booking_app_tx_check` использовалась для проверки транзакций и интеграционных тестов. [Запуск приложения и тестов](../README.md#сборка-запуск-и-тесты)

## Схема и сохранность данных

| Сценарий | Ожидание | Факт | Подтверждение |
|---|---|---|---|
| Чистая установка | Flyway создаёт схему и загружает демонстрационные данные. | V1–V3 успешны. В БД 4 комнаты, 3 пользователя, 8 слотов и 6 броней. Внешние ключи, ограничения слотов и частичный уникальный индекс присутствуют. | [История Flyway и контроль схемы](postgresql-setup.md#подготовка-и-контроль-схемы) |
| Внешние ключи | Записи с отсутствующим пользователем, слотом или комнатой отклоняются. | Все три пробные вставки вернули `23503` по `bookings_user_fk`, `bookings_time_slot_fk` и `time_slots_room_fk`. | Проверка вставок в `booking_app_tx_check` с откатом транзакции. |
| Перезапуск после создания | Бронь доступна по прежнему UUID. | GET вернул `200`, `ACTIVE` и прежний `createdAt` для `f65cb688-77b1-4a10-ba79-a0594bff2ba7`. | [HTTP и SQL](postgresql-setup.md#http-запросы-и-перезапуски) |
| Перезапуск после отмены | Бронь сохраняется со статусом `CANCELLED`, исходный набор загружается один раз. | Тот же UUID и `createdAt=2026-12-15T11:23:14.770903Z`, `version=1`. В БД 7 броней, шесть демонстрационных сохранили статусы и версии. Контрольные суммы V1–V3 совпали с первым запуском. | [HTTP и SQL](postgresql-setup.md#http-запросы-и-перезапуски) |

## HTTP-приёмка

Все пути в таблице начинаются с `/api/v1`.

| Сценарий | Ожидание | Факт | Подтверждение |
|---|---|---|---|
| `GET /rooms` | Фильтр вместимости и стабильная пагинация. | Vega и Sirius → Luna → пустая страница. `totalElements=3` на всех страницах. | [Матрица HTTP](api-verification.md#маршруты-и-результаты) |
| `GET /rooms/{roomId}/slots` | Полуоткрытый период и фильтр доступности. | В интервале `[09:00Z, 11:00Z)` возвращены два слота Orion. `availableOnly=true` оставил 10:00. Неизвестная комната дала `404 ROOM_NOT_FOUND`. | [Матрица HTTP](api-verification.md#маршруты-и-результаты) |
| `GET /bookings` | Своя история с фильтром по статусу и полным счётчиком. | У Anna четыре брони. При `CANCELLED` страницы содержали 2, 1 и 0 записей при `totalElements=3`. История Vera пуста. | [HTTP и SQL](api-verification.md#контрольные-запросы-postgresql) |
| `POST /rooms` | Создание доступно администратору. | Anna получила `403`. Vera получила `201`. PostgreSQL сохранил одну комнату с UUID из ответа. | [Матрица HTTP](api-verification.md#маршруты-и-результаты) |
| `POST /rooms/{roomId}/slots` | Создание доступно администратору, начало уникально в пределах комнаты. | `403` от Anna, `201` от Vera, затем `409 SLOT_ALREADY_EXISTS`. В БД одна строка на пару `(room_id, starts_at)`. | [HTTP и SQL](api-verification.md#контрольные-запросы-postgresql) |
| `POST /bookings` | `201` с `Location` для свободного слота. | UUID в теле и `Location` совпали. Повтор дал `409 SLOT_ALREADY_BOOKED`. Неизвестный слот дал `404 SLOT_NOT_FOUND`. | [Матрица HTTP](api-verification.md#маршруты-и-результаты) |
| `GET /bookings/{id}` | Чтение доступно владельцу и администратору. | Anna и Vera получили `200`, Boris получил `403`. Неизвестный UUID дал `404 BOOKING_NOT_FOUND`. | [Матрица HTTP](api-verification.md#маршруты-и-результаты) |
| `DELETE /bookings/{id}` | `204` с пустым телом при отмене и повторе владельцем. | Boris получил `403`. Оба запроса Anna дали `204`. UUID и `createdAt` сохранились, версия выросла один раз. Повторное бронирование создало новый UUID. | [HTTP и SQL](api-verification.md#контрольные-запросы-postgresql) |
| Параллельное создание и ограничения | Сохраняется одна `ACTIVE` на слот. Конфликты сопоставляются с конкретным ограничением. | Два запроса к разным экземплярам дали `201` и `409`. UUID единственной `ACTIVE` совпал с `Location`. Управляемая проверка INSERT подтвердила `23505` для индекса брони и ограничения слота. | [Параллельный прогон](api-verification.md#параллельное-создание-и-проверка-ошибок) · [Контроль конфликта на INSERT](jpa-transactions.md#проверка-конфликта-на-insert) |
| Валидация и временная граница | Некорректный ввод отклоняется. Правила начала слота сохраняются. | Три запроса дали `400` с ожидаемыми кодами и полями ошибок. Счётчик 10 броней, статусы и версии совпали до и после. Фиксированный `Clock` подтвердил `409 CANCELLATION_CLOSED`, `409 SLOT_ALREADY_STARTED` и `204` для повтора отмены. | [Проверка ошибок](api-verification.md#параллельное-создание-и-проверка-ошибок) · [Временная граница](jpa-transactions.md#проверка-границы-startsat) |
| Финальный JAR и Swagger | Спецификация совпадает с контрактом, бронь сохраняется в PostgreSQL. | Swagger UI вернул `200`. OpenAPI описывает восемь маршрутов, `201` с `Location` и `204` с пустым телом. POST из Swagger вернул `201`, GET — `200` с теми же восемью полями. | [Swagger, HTTP и контрольная запись](build-verification.md#проверка-jar-с-postgresql-и-swagger) |

## Сборка и тесты

| Команда | Среда | Результат |
|---|---|---|
| `./mvnw -Dspring.profiles.active=memory clean verify` | `memory` | 14 тестов. Исполняемый JAR в `target/meeting-room-booking-0.0.1-SNAPSHOT.jar`. |
| `./mvnw -Dtest=PostgresMigrationSmoke -Dspring.profiles.active=postgres,postgres-dev test` | `booking_app_tx_check` | 1 тест. Имя БД совпало, V1–V3 успешны. |
| `./mvnw -Dtest=BookingRollbackSmoke test` | `booking_app_tx_check` | 2 теста. После отката слот `…0005` свободен, после фиксации на `…0006` сохранена `ACTIVE`-бронь. |
| `./mvnw -Dtest=BookingTimeBoundarySmoke,BookingAdminTimeBoundarySmoke test` | `booking_app_tx_check` | 4 теста. Правила на границе времени подтверждены для владельца и администратора. |
| `./mvnw -Dtest=BookingPersistenceAcceptanceSmoke test` | `booking_app_tx_check` | 2 теста. UUID и `createdAt` совпали после commit, пагинация и `COUNT` согласованы, PostgreSQL отклонил вторую `ACTIVE` с `23505` по `bookings_one_active_per_slot_idx`. |

У всех наборов `BUILD SUCCESS`, 0 падений, 0 ошибок и 0 пропусков. Подготовка данных и результаты сборки описаны отдельно. [Сборка, тесты и Swagger](build-verification.md) · [Фиксация и откат](jpa-transactions.md#проверка-фиксации-и-отката-брони)

## SQL истории бронирований

Из журнала `BookingPersistenceAcceptanceSmoke` приведены запросы с сокращёнными псевдонимами. Параметры обозначены `?`.

```sql
SELECT b.id, b.user_id, s.id, b.status, b.created_at,
       s.room_id, s.starts_at, s.ends_at
FROM public.bookings b
JOIN public.time_slots s ON s.id = b.slot_id
WHERE b.user_id = ? AND b.status = ?
ORDER BY b.created_at DESC, b.id DESC
OFFSET ? ROWS FETCH FIRST ? ROWS ONLY;

SELECT count(b.id)
FROM public.bookings b
WHERE b.user_id = ? AND b.status = ?;
```

`JOIN` добавляет комнату и время слота. Одинаковые фильтры по владельцу и статусу дают согласованные `items` и `totalElements`. `COUNT` считает подходящие брони до ограничения страницы. `id DESC` задаёт порядок при одинаковом `created_at`.

Сохранённый `EXPLAIN (ANALYZE, BUFFERS)` для истории со статусом `CANCELLED` показывает `Seq Scan` по `bookings`, обращение к слоту через `time_slots_pkey` и сортировку до ограничения выдачи. Повторная сверка в `booking_app_acceptance` дала тот же состав операций. Фильтру соответствовали 4 отменённые брони Anna, ограничение вернуло 2 строки. Индекс `(user_id, created_at DESC, id DESC)` остаётся кандидатом для истории на большем объёме. [План страницы](query-plans.md#первая-страница-истории-anna-со-статусом-cancelled) · [План подсчёта](query-plans.md#подсчёт-отменённых-броней-anna)
