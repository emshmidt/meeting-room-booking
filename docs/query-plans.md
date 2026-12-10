Исторические планы в начале файла относятся к базе `booking_training`. [Планы текущего API](#планы-запросов-api-в-booking_app) сняты на `booking_app`.

Индексы:
"time_slots_pkey" Уникальное значение, первичный ключ id таблицы time_slots
"time_slots_room_id_starts_at_key" Уникальный индекс по паре (room_id, starts_at)
"bookings_pkey" Уникальное значение, первичный ключ id таблицы bookings

# Найти слоты комнаты по периоду
Составь запрос слотов Orion, начало которых попадает в период:
14 января 2030 года, с 09:00 включительно до 11:00 исключительно, UTC.
Выведи UUID слота, UUID комнаты, начало и конец. Отсортируй по началу.

SELECT s.id, s.room_id, s.starts_at, s.ends_at
FROM public.time_slots AS s
WHERE s.room_id = '00000000-0000-0000-0000-000000000001'
AND starts_at >= '2030-01-14 09:00:00+00' AND starts_at < '2030-01-14 11:00:00+00'
ORDER BY s.starts_at;

Результат: 2 строки слот в 09:00 и 10:00 по UTC для комнаты
Подходящий индекс: (room_id, starts_at). Соответствует равенству по комнате, затем диапазону и сортировке по времени начала.

# История пользователя и кандидат на индекс
Составь запрос всех броней Anna, включая отменённые.
Выведи UUID брони, статус и время создания. 
Порядок — от новых записей к старым, при одинаковом времени — по UUID брони по убыванию.


SELECT b.id, b.status, b.created_at
FROM public.bookings AS b
WHERE b.user_id = '00000000-0000-0000-0000-000000000001'
ORDER BY b.created_at DESC, b.id DESC;

Результат 3 строки брони Anna.
Подходящий индекс: (user_id, created_at DESC, id DESC)
Здесь равенство по пользователю, затем сортировка по времени создания и идентификатору.
Доп память для хранения, обслуживание при изменении данных.
На шести бронях PostgreSQL может предпочесть последовательное чтение, так как это может быть дешевле использования уже существующего индекса.

# План запроса к существующим слотам
1. EXPLAIN
---------------------------------------------------------------------
Index Scan using time_slots_room_id_starts_at_key on time_slots s  (cost=0.15..8.17 rows=1 width=48)

Index Cond: ((room_id = '00000000-0000-0000-0000-000000000001'::uuid) AND (starts_at >= '2030-01-14 12:00:00+03'::timestamp with time zone) AND (starts_at < '2030-01-14 14:00:00+03'::timestamp with time zone))

(2 rows)
Результат запроса — 2 строки. В таблице всего 8 слотов, подходящий уникальный индекс уже существует.

2. EXPLAIN (ANALYZE, BUFFERS)

---------------------------------------------------------------------
Index Scan using time_slots_room_id_starts_at_key on time_slots s  (cost=0.15..8.17 rows=1 width=48) (actual time=0.040..0.043 rows=2.00 loops=1)

Index Cond: ((room_id = '00000000-0000-0000-0000-000000000001'::uuid) AND (starts_at >= '2030-01-14 12:00:00+03'::timestamp with time zone) AND (starts_at < '2030-01-14 14:00:00+03'::timestamp with time zone))

Index Searches: 1

Buffers: shared hit=2

Planning Time: 0.206 ms
Execution Time: 0.079 ms

(6 rows)

# План истории Anna 
EXPLAIN (ANALYZE, BUFFERS)
SELECT b.id, b.status, b.created_at
FROM public.bookings AS b
WHERE b.user_id = '00000000-0000-0000-0000-000000000001'
ORDER BY b.created_at DESC, b.id DESC;

Результат:

Sort  (cost=18.79..18.80 rows=4 width=56) (actual time=0.071..0.074 rows=3.00 loops=1)
Sort Key: created_at DESC, id DESC
Sort Method: quicksort  Memory: 25kB
Buffers: shared hit=1
->  Seq Scan on bookings b  (cost=0.00..18.75 rows=4 width=56) (actual time=0.043..0.047 rows=3.00 loops=1)
Filter: (user_id = '00000000-0000-0000-0000-000000000001'::uuid)
Rows Removed by Filter: 3
Buffers: shared hit=1
Planning Time: 0.191 ms
Execution Time: 0.111 ms
(10 rows)

как читаются брони: последовательно Seq Scan

есть ли отдельный Sort: есть

сколько строк возвращается: 3 (actual rows=3.00, loops=1). Подпись (10 rows) относится к количеству строк текста плана.

чем мог бы помочь предложенный тобой составной индекс на большой истории: 
При выборе подходящего составного индекса PostgreSQL мог бы искать брони пользователя через индекс и получить нужный порядок без отдельной сортировки.

# Эксперимент с индексом на расширенном учебном наборе

## Версия и источник результатов

Сервер PostgreSQL: **18.6 (Postgres.app)**. Версия проверена 23 октября 2026 года командой `SHOW server_version` в базе `booking_training` на `localhost:5432`.

Планы ниже перенесены из сохранённых комментариев `sql/10-day-3-index-lab.sql`. Учебный скрипт при подготовке документа повторно не запускался; показатели относятся к зафиксированным выполнениям пользователя.

## Размер и устройство набора

- Временная таблица `day3_slots_lab`, доступная только в создавшем её соединении.
- Поля: `id uuid`, `room_id uuid NOT NULL`, `starts_at timestamptz NOT NULL`, `ends_at timestamptz NOT NULL`.
- **100 000 строк: 100 условных комнат × 1 000 слотов каждой комнаты.** Сохранённый результат наполнения: `INSERT 0 100000`.
- Для каждой комнаты слоты начинаются с `2030-01-01 00:00:00+00`, идут последовательно с шагом один час и длятся один час.
- Данные сформированы декартовым произведением двух `generate_series`. Общий номер слота: `(room_no - 1) * 1000 + slot_no`; номера преобразованы в UUID дополнением текстового представления слева нулями до 32 символов.
- До первого замера таблица не имела индексов, первичного ключа, уникальных ограничений или внешних ключей. Затем добавлен один неуникальный B-tree индекс.
- Перед обоими замерами выполнен `ANALYZE day3_slots_lab`; данные и условия отбора между замерами не менялись.
- Основная таблица `public.time_slots` и её ограничения в эксперименте не изменялись.

## Точный исследуемый запрос

В обоих случаях использован один запрос: слоты одной условной комнаты с началом в полуоткрытом диапазоне `[2030-01-14 09:00 UTC, 2030-01-14 11:00 UTC)`.

```sql
EXPLAIN (ANALYZE, BUFFERS)
SELECT id, room_id, starts_at, ends_at
FROM day3_slots_lab
WHERE room_id = '00000000-0000-0000-0000-000000000001'
  AND starts_at >= '2030-01-14 09:00:00+00'
  AND starts_at < '2030-01-14 11:00:00+00'
ORDER BY starts_at;
```

Ожидаемый и фактический результат — **2 строки**, слоты с началом в 09:00 и 10:00 UTC. В тексте планов границы показаны в UTC+3: 12:00–14:00; это тот же интервал.

## Полный сохранённый план до индекса

```text
Sort  (cost=2685.01..2685.02 rows=2 width=48) (actual time=14.849..14.851 rows=2.00 loops=1)
Sort Key: starts_at
   Sort Method: quicksort  Memory: 25kB
  Buffers: local hit=935
   ->  Seq Scan on day3_slots_lab  (cost=0.00..2685.00 rows=2 width=48) (actual time=0.088..14.838 rows=2.00 loops=1)
         Filter: ((starts_at >= '2030-01-14 12:00:00+03'::timestamp with time zone) AND (starts_at < '2030-01-14 14:00:00+03'::timestamp with time zone) AND (room_id = '00000000-0000-0000-0000-000000000001'::uuid))
         Rows Removed by Filter: 99998
         Buffers: local hit=935
 Planning:
   Buffers: shared hit=14 dirtied=1
 Planning Time: 0.701 ms
 Execution Time: 14.890 ms
(12 rows)
```

## Созданный индекс

```sql
CREATE INDEX day3_slots_lab_room_start_idx
ON day3_slots_lab (room_id, starts_at);
```

B-tree используется по умолчанию. Индекс неуникальный: первым идёт `room_id`, вторым `starts_at`. Равенство по комнате ограничивает область поиска, затем применяется диапазон времени; такой порядок также соответствует сортировке начала слотов одной комнаты.

После создания индекса перед вторым замером обновлена статистика:

```sql
ANALYZE day3_slots_lab;
```

## Полный сохранённый план после индекса

```text
Index Scan using day3_slots_lab_room_start_idx on day3_slots_lab  (cost=0.42..10.21 rows=2 width=48) (actual time=0.061..0.062 rows=2.00 loops=1)
Index Cond: ((room_id = '00000000-0000-0000-0000-000000000001'::uuid) AND (starts_at >= '2030-01-14 12:00:00+03'::timestamp with time zone) AND (starts_at < '2030-01-14 14:00:00+03'::timestamp with time zone))
  Index Searches: 1
  Buffers: local hit=1 read=3
Planning:
  Buffers: shared hit=18, local read=1
Planning Time: 0.475 ms
Execution Time: 0.087 ms
(8 rows)
```

## Сравнение

| Показатель | До индекса | После индекса |
|---|---|---|
| Способ чтения | `Seq Scan` | `Index Scan` по `day3_slots_lab_room_start_idx` |
| Отдельная сортировка | `Sort`, quicksort, 25 kB | Нет отдельного узла `Sort` |
| Оценка выходных строк | 2 | 2 |
| Фактические выходные строки | 2 при `loops=1` | 2 при `loops=1` |
| Строки, отброшенные фильтром | 99 998 | Отдельный `Filter` не показан; условия находятся в `Index Cond` |
| Буферы выполнения | `local hit=935` | `local hit=1 read=3` |
| Полная стоимость верхнего узла, условные единицы | 2685.02 | 10.21 |
| Planning Time | 0.701 ms | 0.475 ms |
| Execution Time | 14.890 ms | 0.087 ms |

До индекса PostgreSQL последовательно прочитал таблицу, отфильтровал 99 998 строк и отдельно отсортировал две подходящие. После индекса поиск выполнен по комнате и диапазону начала; отдельная сортировка исчезла. Результат остался тем же, а время выполнения в сохранённом опыте снизилось с 14.890 до 0.087 мс.

В обоих планах оценка количества выходных строк совпала с фактом: **2**. Числа `0.701 ms` и `0.475 ms` — время планирования, а не оценки числа строк. Подписи `(12 rows)` и `(8 rows)` означают количество строк текста планов, а не число найденных слотов.

Буферы `local` относятся к временной таблице и её индексу. Показатели буферов родительского узла включают обращения дочернего узла: два упоминания `local hit=935` в первом плане не нужно складывать. Отдельный раздел `Planning` описывает обращения при планировании, а не при выполнении запроса. `read` означает чтение блока в буфер PostgreSQL, но сам по себе не доказывает физическое чтение с диска: данные могли находиться в кеше ОС.

## Ограничения замера

- Сохранено по одному выполнению до и после. Кеши, текущая нагрузка и накладные расходы измерения могут влиять на время; это учебное наблюдение, а не гарантия постоянного ускорения.
- После создания индекса повторён `ANALYZE`; оценки планировщика могут зависеть от собранной статистики.
- Данные равномерные и синтетические, таблица временная, отбор очень узкий — 2 строки из 100 000. Результат нельзя автоматически переносить на другие запросы, рабочую нагрузку или обычную постоянную таблицу.
- Время создания индекса, его фактический размер и замедление записей здесь не измерялись. Эти затраты не входят в приведённое `Execution Time` исследуемого `SELECT`.
- Подходящий индекс не обязывает планировщик выбирать индексное чтение для любого запроса: на маленьком наборе или при широком отборе последовательное чтение может оказаться выгоднее.

## Цена дополнительного индекса

Индекс занимает дополнительное место для ключей и служебной структуры. В этом опыте он временный и существует вместе с таблицей в рамках соединения; точный размер не сохранён и здесь не оценивается числом.

Добавление строк и изменение индексируемых значений требуют обслуживания индекса; удаление и последующая очистка также создают дополнительную работу. Создание самого индекса требует времени и ресурсов, поэтому решение оценивают с учётом частоты запросов и записей. Ускорение узкого `SELECT` не означает бесплатного ускорения всей работы с таблицей.

Для истории Anna сохранён отдельный план `Seq Scan → Sort`: он возвращает **3 брони**, отбрасывая 3 другие строки. Предложенный индекс `(user_id, created_at DESC, id DESC)` остаётся кандидатом для большой истории; в данном эксперименте он не создавался и его эффект не измерялся.

# Планы запросов API в booking_app

Контрольный прогон **10 декабря 2026 года** выполнен на PostgreSQL **18.7 (Postgres.app)** в базе `booking_app`. В снимке было **5 комнат, 9 слотов и 7 броней**. Запросы повторены с параметрами из [HTTP-проверки](jpa-queries.md#проверка-get-и-сравнение-профилей) в одной транзакции только для чтения с `TimeZone=Europe/Moscow`. Для фильтра доступности зафиксирован `now=2026-12-10T11:37:23Z`.

В SQL ниже параметры заменены литералами. В частности, план доступных слотов отражает условие `status = 'ACTIVE'`. Общий план подготовленного запроса со статусом-параметром может выбрать другой способ чтения. Буферы выполнения на родительских узлах включают обращения дочерних узлов. `Index Searches` и `loops` относятся к работе PostgreSQL внутри одного SQL-запроса.

## Слоты Orion за период

```sql
EXPLAIN (ANALYZE, BUFFERS)
SELECT s.id, s.ends_at, s.room_id, s.starts_at
FROM public.time_slots s
WHERE s.room_id = '00000000-0000-0000-0000-000000000001'
  AND s.starts_at >= TIMESTAMPTZ '2030-01-14 09:00:00+00'
  AND s.starts_at <  TIMESTAMPTZ '2030-01-14 11:00:00+00'
ORDER BY s.starts_at, s.id
FETCH FIRST 20 ROWS ONLY;
```

```text
Limit  (cost=8.18..8.23 rows=2 width=48) (actual time=0.021..0.021 rows=2.00 loops=1)
  Buffers: shared hit=11
  ->  Incremental Sort  (cost=8.18..8.23 rows=2 width=48) (actual time=0.020..0.020 rows=2.00 loops=1)
        Sort Key: starts_at, id
        Presorted Key: starts_at
        Full-sort Groups: 1  Sort Method: quicksort  Average Memory: 25kB  Peak Memory: 25kB
        Buffers: shared hit=11
        ->  Index Scan using time_slots_room_start_key on time_slots s  (cost=0.15..8.17 rows=1 width=48) (actual time=0.003..0.003 rows=2.00 loops=1)
              Index Cond: ((room_id = '00000000-0000-0000-0000-000000000001'::uuid) AND (starts_at >= '2030-01-14 12:00:00+03'::timestamp with time zone) AND (starts_at < '2030-01-14 14:00:00+03'::timestamp with time zone))
              Index Searches: 1
              Buffers: shared hit=2
Planning:
  Buffers: shared hit=29
Planning Time: 0.150 ms
Execution Time: 0.029 ms
```

Узел `Index Scan` по `time_slots_room_start_key` вернул 2 строки при оценке в 1. В `Index Cond` вошли UUID комнаты и обе границы периода. `Incremental Sort` использовал готовый порядок по `starts_at` и дополнил его сортировкой по `id`. Пиковая память сортировки — 25 kB. Для чтения по индексу зафиксировано `shared hit=2`. Значения `12:00+03` и `14:00+03` соответствуют `09:00Z` и `11:00Z`.

## Доступные слоты Orion

```sql
EXPLAIN (ANALYZE, BUFFERS)
SELECT s.id, s.ends_at, s.room_id, s.starts_at
FROM public.time_slots s
WHERE s.room_id = '00000000-0000-0000-0000-000000000001'
  AND s.starts_at >= TIMESTAMPTZ '2030-01-14 09:00:00+00'
  AND s.starts_at <  TIMESTAMPTZ '2030-01-14 11:00:00+00'
  AND s.starts_at >  TIMESTAMPTZ '2026-12-10 11:37:23+00'
  AND NOT EXISTS (
    SELECT b.id FROM public.bookings b
    WHERE b.slot_id = s.id AND b.status = 'ACTIVE'
  )
ORDER BY s.starts_at, s.id
FETCH FIRST 20 ROWS ONLY;
```

```text
Limit  (cost=19.49..19.54 rows=2 width=48) (actual time=0.015..0.016 rows=1.00 loops=1)
  Buffers: shared hit=6
  ->  Incremental Sort  (cost=19.49..19.54 rows=2 width=48) (actual time=0.015..0.016 rows=1.00 loops=1)
        Sort Key: s.starts_at, s.id
        Presorted Key: s.starts_at
        Full-sort Groups: 1  Sort Method: quicksort  Average Memory: 25kB  Peak Memory: 25kB
        Buffers: shared hit=6
        ->  Nested Loop Anti Join  (cost=4.31..19.48 rows=1 width=48) (actual time=0.014..0.014 rows=1.00 loops=1)
              Join Filter: (b.slot_id = s.id)
              Rows Removed by Join Filter: 3
              Buffers: shared hit=6
              ->  Index Scan using time_slots_room_start_key on time_slots s  (cost=0.15..8.18 rows=1 width=48) (actual time=0.001..0.001 rows=2.00 loops=1)
                    Index Cond: ((room_id = '00000000-0000-0000-0000-000000000001'::uuid) AND (starts_at >= '2030-01-14 12:00:00+03'::timestamp with time zone) AND (starts_at < '2030-01-14 14:00:00+03'::timestamp with time zone) AND (starts_at > '2026-12-10 14:37:23+03'::timestamp with time zone))
                    Index Searches: 1
                    Buffers: shared hit=2
              ->  Bitmap Heap Scan on bookings b  (cost=4.16..11.27 rows=3 width=16) (actual time=0.005..0.005 rows=2.00 loops=2)
                    Recheck Cond: (status = 'ACTIVE'::text)
                    Heap Blocks: exact=2
                    Buffers: shared hit=4
                    ->  Bitmap Index Scan on bookings_one_active_per_slot_idx  (cost=0.00..4.16 rows=3 width=0) (actual time=0.003..0.003 rows=4.00 loops=2)
                          Index Searches: 2
                          Buffers: shared hit=2
Planning:
  Buffers: shared hit=21
Planning Time: 0.085 ms
Execution Time: 0.026 ms
```

Чтение слотов по `time_slots_room_start_key` вернуло 2 строки. В `Index Cond` добавилось строгое условие `starts_at > now`. PostgreSQL реализовал `NOT EXISTS` как `Nested Loop Anti Join`. `Bitmap Index Scan` по частичному `bookings_one_active_per_slot_idx` выполнился дважды, после чего активные брони сопоставлялись со слотами по `Join Filter: b.slot_id = s.id`. У чтения слотов и узла `Bitmap Index Scan` по `shared hit=2`. Доступным остался один слот на `10:00Z`. `Incremental Sort` сохранил порядок `starts_at, id`.

## Первая страница истории Anna

```sql
EXPLAIN (ANALYZE, BUFFERS)
SELECT b.id, b.user_id, s.id, b.status, b.created_at,
       s.room_id, s.starts_at, s.ends_at
FROM public.bookings b
JOIN public.time_slots s ON s.id = b.slot_id
WHERE b.user_id = '00000000-0000-0000-0000-000000000001'
ORDER BY b.created_at DESC, b.id DESC
FETCH FIRST 2 ROWS ONLY;
```

```text
Limit  (cost=38.67..38.68 rows=2 width=120) (actual time=0.010..0.010 rows=2.00 loops=1)
  Buffers: shared hit=9
  ->  Sort  (cost=38.67..38.68 rows=3 width=120) (actual time=0.010..0.010 rows=2.00 loops=1)
        Sort Key: b.created_at DESC, b.id DESC
        Sort Method: quicksort  Memory: 25kB
        Buffers: shared hit=9
        ->  Nested Loop  (cost=0.15..38.65 rows=3 width=120) (actual time=0.005..0.008 rows=4.00 loops=1)
              Buffers: shared hit=9
              ->  Seq Scan on bookings b  (cost=0.00..18.12 rows=3 width=88) (actual time=0.003..0.003 rows=4.00 loops=1)
                    Filter: (user_id = '00000000-0000-0000-0000-000000000001'::uuid)
                    Rows Removed by Filter: 3
                    Buffers: shared hit=1
              ->  Index Scan using time_slots_pkey on time_slots s  (cost=0.15..6.84 rows=1 width=48) (actual time=0.001..0.001 rows=1.00 loops=4)
                    Index Cond: (id = b.slot_id)
                    Index Searches: 4
                    Buffers: shared hit=8
Planning:
  Buffers: shared hit=10
Planning Time: 0.130 ms
Execution Time: 0.017 ms
```

`Seq Scan` передал на соединение 4 брони из 7, ещё 3 строки отбросил фильтр по `user_id`. Чтение по `time_slots_pkey` выполнилось четыре раза внутри одного SQL-запроса. `Sort` использовал `quicksort` и 25 kB, а `Limit` вернул 2 строки. Для всего запроса зафиксировано `shared hit=9`, из них 1 на чтении броней и 8 на поиске слотов.

## Первая страница истории Anna со статусом CANCELLED

```sql
EXPLAIN (ANALYZE, BUFFERS)
SELECT b.id, b.user_id, s.id, b.status, b.created_at,
       s.room_id, s.starts_at, s.ends_at
FROM public.bookings b
JOIN public.time_slots s ON s.id = b.slot_id
WHERE b.user_id = '00000000-0000-0000-0000-000000000001'
  AND b.status = 'CANCELLED'
ORDER BY b.created_at DESC, b.id DESC
FETCH FIRST 2 ROWS ONLY;
```

```text
Limit  (cost=27.94..27.95 rows=1 width=120) (actual time=0.006..0.007 rows=2.00 loops=1)
  Buffers: shared hit=7
  ->  Sort  (cost=27.94..27.95 rows=1 width=120) (actual time=0.006..0.006 rows=2.00 loops=1)
        Sort Key: b.created_at DESC, b.id DESC
        Sort Method: quicksort  Memory: 25kB
        Buffers: shared hit=7
        ->  Nested Loop  (cost=0.15..27.93 rows=1 width=120) (actual time=0.004..0.005 rows=3.00 loops=1)
              Buffers: shared hit=7
              ->  Seq Scan on bookings b  (cost=0.00..19.75 rows=1 width=88) (actual time=0.002..0.003 rows=3.00 loops=1)
                    Filter: ((user_id = '00000000-0000-0000-0000-000000000001'::uuid) AND (status = 'CANCELLED'::text))
                    Rows Removed by Filter: 4
                    Buffers: shared hit=1
              ->  Index Scan using time_slots_pkey on time_slots s  (cost=0.15..8.17 rows=1 width=48) (actual time=0.000..0.000 rows=1.00 loops=3)
                    Index Cond: (id = b.slot_id)
                    Index Searches: 3
                    Buffers: shared hit=6
Planning:
  Buffers: shared hit=5
Planning Time: 0.037 ms
Execution Time: 0.013 ms
```

`Seq Scan` передал 3 брони при оценке в 1 и отбросил 4 строки. `time_slots_pkey` использовался три раза. `Sort` по `created_at DESC, id DESC` использовал `quicksort` и 25 kB. На страницу попали 2 строки. Для всего запроса зафиксировано `shared hit=7`, из них 1 на чтении броней и 6 на поиске слотов.

## Подсчёт отменённых броней Anna

```sql
EXPLAIN (ANALYZE, BUFFERS)
SELECT count(b.id)
FROM public.bookings b
WHERE b.user_id = '00000000-0000-0000-0000-000000000001'
  AND b.status = 'CANCELLED';
```

```text
Aggregate  (cost=19.75..19.76 rows=1 width=8) (actual time=0.003..0.004 rows=1.00 loops=1)
  Buffers: shared hit=1
  ->  Seq Scan on bookings b  (cost=0.00..19.75 rows=1 width=16) (actual time=0.002..0.002 rows=3.00 loops=1)
        Filter: ((user_id = '00000000-0000-0000-0000-000000000001'::uuid) AND (status = 'CANCELLED'::text))
        Rows Removed by Filter: 4
        Buffers: shared hit=1
Planning:
  Buffers: shared hit=3
Planning Time: 0.014 ms
Execution Time: 0.007 ms
```

`Seq Scan` передал в агрегат 3 строки при оценке в 1. Фильтр отклонил 4 строки. Сканирование выполнено один раз, `shared hit=1`. `Aggregate` вернул одну строку со значением `3`.

## Контроль выборки и вывод об индексах

Контрольный SQL вернул `all_bookings=4` и `cancelled_bookings=3`. Эти значения совпали с `totalElements` в ответах API. Первая страница с `size=2` содержала `20d66a0e-bc2d-433d-8514-7602ea26c2f0` и `00000000-0000-0000-0000-000000000003` в обоих вариантах истории.

```sql
SELECT count(*) AS all_bookings,
       count(*) FILTER (WHERE status = 'CANCELLED') AS cancelled_bookings
FROM public.bookings
WHERE user_id = '00000000-0000-0000-0000-000000000001';
```

Поиск слотов использовал существующий составной индекс даже на девяти строках. В [эксперименте на 100 000 слотах](#эксперимент-с-индексом-на-расширенном-учебном-наборе) запрос с близкими условиями перешёл с `Seq Scan` на `Index Scan`. В запросе API дополнительный ключ `id` оставил `Incremental Sort`.

Индекс `(user_id, created_at DESC, id DESC)` остаётся кандидатом для истории на более крупном наборе. Если планировщик его выберет, индекс может ограничить поиск по пользователю и дать нужный порядок. Для `CANCELLED` понадобится отдельная проверка `status`, поскольку этой колонки в кандидате нет. На семи бронях измерен текущий `Seq Scan` с сортировкой. Оценка эффекта кандидата требует замера на репрезентативном объёме данных. Миграция индекса по результатам этого прогона не добавлена.
