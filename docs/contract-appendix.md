# Приложение к плану backend: уточнения контракта

Это решения, принятые при разработке frontend на мок-бэкенде. Приоритет для бизнес-правил: это приложение, затем разделы 11-16 `plan_backend.md`, затем `models.ts` и `admin-models.ts`. Для форм DTO `models.ts` и `admin-models.ts` важнее раздела 14.3 плана (клиент уже собран по нему). Пути в тексте даны относительно `backend/`; `../frontend/` - справка только для чтения, не изменяется без явной просьбы пользователя.

## А. Источники и приоритет

- Бизнес-правила: это приложение > разделы 11-16 плана > `../frontend/src/app/core/api/models.ts` и `../frontend/src/app/core/api/admin-models.ts`.
- Формы DTO: `../frontend/src/app/core/api/models.ts` и `../frontend/src/app/core/api/admin-models.ts` > раздел 14.3 плана.
- Каждый эндпоинт из `../frontend/src/mocks/endpoints.ts` должен быть реализован.

Расхождения перечня (сравнение `../frontend/src/mocks/endpoints.ts` с разделами 14.4-14.10 плана, в обе стороны): нет (по 59 эндпоинтов).

## Б. Ошибки

- Формат `application/problem+json`; клиенту в каждой ошибке нужны `title`, `status`, `detail`, `code` (в том числе в 401/403 из фильтра и entry point, а также в ошибках `/api/reports/export`: клиент получает их как Blob и разбирает JSON).
- Ошибки 409/422, относящиеся к полю, заполняют `errors[]`:

| code | field |
|---|---|
| USERNAME_TAKEN | `username` |
| EMAIL_TAKEN | `email` |
| CATEGORY_NAME_TAKEN | `name` |
| GROUP_NAME_TAKEN | `name` |
| CATEGORY_DEPTH_EXCEEDED | `parentId` |
| MEMBER_NOT_EXECUTOR | `groupIds` (пользователи) или `memberIds` (группы) |
| LAST_ADMIN | `role` или `active` (то поле, которое вызвало ошибку) |
| UNKNOWN_TEMPLATE_VARIABLE | `subject` или `body` |
| SCHEDULE_NO_WORKING_DAYS | `days` |

- Вложенные имена: `days[i].startTime` (индекс списка); `priorityFactors.HIGH` (ключ map через точку; Spring по умолчанию дает `priorityFactors[HIGH]`, поэтому имя поля нужно преобразовать); `entries` (матрица приоритетов целиком).
- Новый код 422 `EMAIL_NOT_FAILED`: повтор письма, статус которого не FAILED; `detail`: «Повторить можно только письмо со статусом «Ошибка».». При успешном повторе status=PENDING, attempts=0, `last_error` сохраняется.
- Видимость: невидимая заявка - 403 FORBIDDEN, несуществующая - 404 NOT_FOUND (есть в разделе 7 плана).

## В. События заявки (`TicketEventDto.oldValue/newValue`)

Значения - строки для показа, а не id.

| Тип | newValue |
|---|---|
| AUTO_ASSIGNED | «<ФИО исполнителя> (<название группы>)» |
| ROUTING_FAILED | «Не указана категория» или «Нет доступных исполнителей» |
| ASSIGNEE_CHANGED | ФИО (null = нет) |
| GROUP_CHANGED | название группы (null = нет) |
| CATEGORY_CHANGED | «Родитель / Подкатегория» (для корневой - только имя) |
| PRIORITY_CHANGED | значение enum (`HIGH`) |
| SLA_WARNING, SLA_BREACHED | `RESPONSE` или `RESOLUTION` |
| ATTACHMENT_ADDED | имя файла |
| RATED | оценка (`"5"`) |
| ESCALATED | null |

oldValue по моку:

- AUTO_ASSIGNED - oldValue: null.
- ROUTING_FAILED - oldValue: null.
- ASSIGNEE_CHANGED - oldValue: ФИО прежнего исполнителя или null; при автоназначении актора (переход #1) - null; при деактивации пользователя - его ФИО (newValue = null).
- GROUP_CHANGED - oldValue: название прежней группы или null.
- CATEGORY_CHANGED - oldValue: прежняя категория в том же формате, что newValue, или null.
- PRIORITY_CHANGED - oldValue: прежнее значение enum.
- SLA_WARNING - oldValue: null (решение по умолчанию; мок не создает события этого типа).
- SLA_BREACHED - oldValue: null (решение по умолчанию; мок не создает события этого типа).
- ATTACHMENT_ADDED - oldValue: null.
- RATED - oldValue: null.
- ESCALATED - oldValue: null.

Напоминание (раздел 14.5 плана): автоназначение актора при переходе #1 создает событие ASSIGNEE_CHANGED (actor = актор).

## Г. Вложения

Multipart: часть `files`, повторяемая 1-5 раз, и необязательная часть `commentId`. Не `files[]`.

## Д. Отчеты (дополнение к разделу 13 плана)

- Когорта - заявки, созданные в `[start 00:00, end+1 00:00)` в `APP_TIMEZONE`.
- Сравнение (`/api/reports/compare`): период сравнения использует `granularity`, определенный для основного периода. Ошибки валидации основного периода (`start`, `end`, `granularity`) выбрасываются раньше ошибок периода сравнения (`compareStart`, `compareEnd`), то есть в одном ответе они не объединяются.
- `slaBreaches` в byCategory/byPriority/byAssignee - заявки когорты с `resolution_breached_at IS NOT NULL` в ЛЮБОМ статусе (включая активные). Карточка SLA (`sla.breached`) считает только CLOSED. Различие намеренное: разбивки учитывают нарушения и у еще не закрытых заявок, карточка SLA - только итог по закрытым.
- Нарушение берется только из сохраненных отметок (их ставят SlaMonitoringService, переход #4 и первая реакция). Отметки монотонны: заявка, решенная или получившая ответ с опозданием, остается нарушенной (мок вычисляет нарушения лениво; расхождение не больше интервала планировщика).
- `timeline.closed` - все заявки с `closed_at` в периоде (не только когорта); `created` - когорта. Поэтому сумма «Закрыто» в динамике может отличаться от KPI `closed`.
- byCategory/byPriority/byAssignee содержат только непустые группы. Сортировка: по `total` (byAssignee - по `assigned`) по убыванию, затем по названию по возрастанию. Клиент сам дополняет byPriority до 4 строк.
- Заявки без исполнителя в byAssignee не учитываются (отдельной строки для них нет).
- Округление: средние минуты - до 0,1; `avgRating` - до 0,01; `compliancePercent` - до 0,1.
- 400 VALIDATION_FAILED с `errors[]` (как в `../frontend/src/mocks/handlers/reports.ts` и `../frontend/src/mocks/rules/report-summary.ts`):

| field | Условие | message |
|---|---|---|
| `start`, `end` (в compare также `compareStart`, `compareEnd`) | даты нет или она не в формате; обе ошибочные даты периода перечисляются вместе | «Укажите дату в формате ГГГГ-ММ-ДД» |
| `end` / `compareEnd` | начало периода позже окончания | «Дата окончания раньше даты начала» |
| `end` / `compareEnd` | период длиннее 731 дня (обе границы включительно) | «Период не больше 731 дня» |
| `granularity` | значение не DAY, WEEK, MONTH | «Недопустимый шаг» |

- Экспорт: клиент берет имя файла из `Content-Disposition` (`filename*=UTF-8''...` и/или `filename=`); запасное имя `report_YYYYMMDD_YYYYMMDD.xlsx`. Листы - как в разделе 13 плана; эталонный генератор - `../frontend/src/mocks/rules/report-workbook.ts`.

## Е. Справочники и администрирование

- Имя категории уникально среди соседей (с тем же родителем) без учета регистра (индекс в плане уже это делает).
- SLA подкатегории: оба норматива заданы или оба null (CHECK в разделе 6 плана); у клиента один флажок «Наследовать от родителя».
- Пароль, заданный вручную при создании пользователя, тоже выставляет `must_change_password=true`.
- События безопасности администратора: `username` - действующий администратор; `details` на русском, без пароля.
- Удаление группы: 409 GROUP_IN_USE только при незакрытых заявках группы (не CLOSED/CANCELLED); у закрытых `assigned_group_id = NULL` (FK ON DELETE SET NULL). Удаление категории убирает ее из групп (`category_group` ON DELETE CASCADE). Оба правила следуют из схемы; покрываются интеграционными тестами.
- Категории группы независимы (корневая не подразумевает дочерние).
- Временный пароль: 12 символов, криптографически случайный, алфавит без неоднозначных символов, не меньше 1 буквы и 1 цифры (эталон `../frontend/src/mocks/rules/temp-password.ts`); никогда не пишется в лог, журнал и outbox.

## Ж. Уведомления (дополнение к разделу 11 плана; приоритет над его таблицей)

- Общее: шаблон отсутствует или отключен - ничего ни по одному каналу. Получатели без повторов, только активные пользователи, инициатор исключается. Исключение: TICKET_CREATED_REQUESTER. In-app `title` - отрендеренная тема (<= 255), `body` - отрендеренный текст, обрезанный до 1000. У SLA_DIGEST_OPERATOR `NotificationDto.ticketId/ticketNumber` = null.

| Событие | Код | Получатели | Каналы | Доп. переменные |
|---|---|---|---|---|
| создание (после маршрутизации) | TICKET_CREATED_REQUESTER | заявитель (инициатор НЕ исключается) | e-mail | - |
| то же | TICKET_CREATED_OPERATOR | активные OPERATOR | in-app, e-mail | routingResult |
| то же, если маршрутизация назначила исполнителя или группу | TICKET_ASSIGNED_EXECUTOR | исполнитель; если нет - активные EXECUTOR назначенной группы | in-app, e-mail | - |
| PATCH assignee; PATCH classification, если повторная маршрутизация изменила исполнителя/группу | TICKET_ASSIGNED_EXECUTOR | новый исполнитель, если assigneeId сменился на не-null; иначе, если assigneeId = null и groupId сменился на не-null, - исполнители группы; иначе никто | in-app, e-mail | - |
| смена статуса -> RESOLVED | TICKET_RESOLVED_REQUESTER | заявитель | in-app, e-mail | resolution |
| -> CLOSED | TICKET_CLOSED_REQUESTER | заявитель | in-app, e-mail | resolution |
| -> IN_PROGRESS, AWAITING_REQUESTER, CANCELLED | TICKET_STATUS_CHANGED_REQUESTER | заявитель | in-app, e-mail | comment = комментарий перехода (публичный) |
| дополнительно при RESOLVED -> IN_PROGRESS | TICKET_REOPENED_STAFF | исполнитель + операторы | in-app, e-mail | comment |
| публичный комментарий заявителя заявки (`authorId` = `requester_id`, при любой роли автора) | TICKET_COMMENT_STAFF | исполнитель; если нет - операторы | in-app, e-mail | comment = текст |
| публичный комментарий другого автора | TICKET_COMMENT_REQUESTER | заявитель | in-app, e-mail | comment = текст |
| внутренний комментарий | нет | - | - | - |
| ручная эскалация | TICKET_ESCALATED | (исполнитель; если нет - активные EXECUTOR назначенной группы) + операторы; из этого списка остаются только роли OPERATOR, EXECUTOR, ADMIN (REQUESTER и ANALYST исключаются, так как причина - внутренний комментарий; все ADMIN отдельно не добавляются) | in-app, e-mail | comment = причина |
| SLA_WARNING, SLA_BREACHED, SLA_DIGEST_OPERATOR | по плану, раздел 11 (получатели и каналы - таблица плана) | | | |
| деактивация пользователя | нет | - | - | - |

- Комментарии, созданные внутри смены статуса, не порождают TICKET_COMMENT_* (текст несет уведомление о статусе). Комментарий заявителя, возвращающий AWAITING_REQUESTER -> IN_PROGRESS, порождает только TICKET_COMMENT_STAFF (отдельного уведомления персоналу о статусе нет; заявитель как инициатор ничего не получает).
- Переменные: все переменные шаблона всегда присутствуют, отсутствующее значение - ''. Даты (`createdAt`, `responseDueAt`, `resolutionDueAt`) - `dd.MM.yyyy HH:mm` в `APP_TIMEZONE`. `category` - «Родитель / Имя», корневая - «Имя», без категории - «Без категории». `priority`, `status` - русские подписи из `../frontend/src/app/shared/format/labels.ts` (те же, что на бейджах клиента). `assigneeName` при пустом значении - «Не назначен»; `groupName` - «-». `ticketUrl` = `APP_BASE_URL` + `/tickets/{id}`.
- `routingResult`: исполнитель найден - `назначено группе «G», исполнитель N`; только группа - `назначено группе «G», исполнитель не найден`; нет категории - `не выполнена: нет категории`; иначе `не выполнена: нет подходящих исполнителей`.
- `ticketsList` (сводка): по строке на заявку в формате примера из `../frontend/src/mocks/seed/templates.ts`.
- Синтаксис `{{name}}`, пробелы внутри скобок допустимы; любое `{{...}}`, содержимое которого после trim не входит в переменные шаблона, - 422 UNKNOWN_TEMPLATE_VARIABLE (поле `subject` или `body`). Список переменных каждого шаблона - константа в коде (не колонка таблицы). Коды, названия, темы, тексты, переменные и значения для предпросмотра берутся дословно из `../frontend/src/mocks/seed/templates.ts` (13 шаблонов; базовые переменные `ticketNumber, title, requesterName, createdAt, category, priority, status, ticketUrl, recipientName` плюс дополнительные; у SLA_DIGEST_OPERATOR ровно `recipientName, ticketsList`). Эталонный рендерер: `../frontend/src/mocks/rules/template-render.ts`. Seed V10 переносит тексты дословно.
- In-app API: `POST /api/notifications/{id}/read` для чужого или несуществующего id - 404 NOT_FOUND; повторное прочтение - 204 без изменений; `unreadOnly` принимает только `true` или `false` (иначе 400); сортировка createdAt desc, id desc.

## З. Ожидания клиента при интеграции

- В dev клиент проксирует только `/api` на `http://localhost:8080` (`../frontend/proxy.conf.json`): backend слушает 8080, CORS не нужен; Swagger открывается напрямую на 8080.
- `Authorization: Bearer`; при 401 клиент выходит из системы; при 403 PASSWORD_CHANGE_REQUIRED клиент перенаправляет на смену пароля.
- Пагинация с 0, `size` по умолчанию 20, максимум 100; `PageResponse` - как в разделе 14.1 плана.
- Оптимистическая блокировка: клиент передает `version` в мутациях заявки; 409 VERSION_CONFLICT.
- DTO = `../frontend/src/app/core/api/models.ts`, `../frontend/src/app/core/api/admin-models.ts`. Позже клиент сгенерирует типы из `/v3/api-docs` (openapi-typescript) и проверит совместимость, поэтому имена свойств и nullability должны совпадать.
- Демо-данные (Ф9) = `../frontend/src/mocks/seed/users.ts`, `catalog.ts` (логины, ФИО, роли, группы, активность, mustChangePassword, пароль `Demo2026`, группы, подкатегории); демо-заявки произвольные.

## И. Решения по умолчанию, принятые при разработке клиента

В силе, пока пользователь их не изменит.

- Пароль, заданный вручную, - mustChangePassword (раздел Е).
- Уникальность имени категории - среди соседей.
- SLA подкатегории - оба норматива или ни одного.
- Код EMAIL_NOT_FAILED.
- Категории групп независимы.
- Разбивки отчета учитывают нарушения у активных заявок, хотя карточка SLA считает только CLOSED (раздел Д).
- TICKET_COMMENT_STAFF - при публичном комментарии пользователя, указанного в заявке заявителем, независимо от его роли (раздел Ж).
- `timeline.closed` не ограничен когортой.
- Комментарии смены статуса не создают TICKET_COMMENT_*.
- Внутренние комментарии никого не уведомляют.
- Ответ заявителя - только TICKET_COMMENT_STAFF.
- При деактивации уведомления нет.
