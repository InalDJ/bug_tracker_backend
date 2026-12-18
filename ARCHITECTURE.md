# Backend Helpdesk: как всё устроено

Документ для тех, кто видит этот код впервые. Все ссылки `файл:строка` даны относительно папки `backend/`. Сокращение `J/` ниже означает `src/main/java/com/helpdesk/`. Номера строк могут уплыть после правок, поэтому ищите метод по имени рядом с номером.

## Содержание

1. [Что это за система](#1-что-это-за-система)
2. [Общая картина](#2-общая-картина)
3. [Модули (пакеты)](#3-модули-пакеты)
4. [Модель данных](#4-модель-данных)
5. [Основные потоки](#5-основные-потоки)
6. [Безопасность](#6-безопасность)
7. [Фоновые задачи и слушатели событий](#7-фоновые-задачи-и-слушатели-событий)
8. [Справочник REST-эндпоинтов](#8-справочник-rest-эндпоинтов)
9. [Конфигурация и запуск](#9-конфигурация-и-запуск)
10. [Глоссарий и шпаргалка "где менять"](#10-глоссарий-и-шпаргалка-где-менять)

---

## 1. Что это за система

Это backend службы поддержки (helpdesk, по сути баг-трекер). Сотрудник или клиент заводит заявку ("тикет"): что сломалось или что нужно. Система сама выбирает исполнителя, считает сроки реакции и решения (SLA), следит за ними, шлёт уведомления и письма, ведёт историю и отчёты.

Аналогия: это электронная приёмная. Заявка приходит на стойку, система выбирает наименее занятого мастера, на часах запускается таймер, а если мастер не успевает, об этом узнают все заинтересованные.

### Кто пользуется (роли)

| Роль | Кто это | Что делает |
|---|---|---|
| `REQUESTER` | Заявитель | Создаёт заявки, комментирует свои, оценивает решение |
| `OPERATOR` | Оператор | Принимает и сортирует заявки, назначает исполнителей, меняет классификацию |
| `EXECUTOR` | Исполнитель | Работает над заявками своих групп |
| `ANALYST` | Аналитик | Только отчёты (`/api/reports/**`); к заявкам доступа нет |
| `ADMIN` | Администратор | Всё, включая настройки, справочники, пользователей, эскалацию |

Роли заданы в `J/user/entity/UserRole.java`.

### Стек простыми словами

- Java 21 и Spring Boot 4.2 (каркас приложения), сборка Gradle (`build.gradle.kts`).
- Веб-сервер Jetty (Tomcat исключён, `build.gradle.kts:23`).
- PostgreSQL как база; JPA/Hibernate работает с таблицами, `ddl-auto: validate` (Hibernate только проверяет схему, не меняет её).
- Flyway накатывает SQL-миграции из `src/main/resources/db/migration/`.
- Spring Security и JWT (библиотека jjwt) для входа без серверной сессии.
- Apache POI для выгрузки отчётов в xlsx, Caffeine для кэша отчёта.
- springdoc даёт Swagger-документацию API (по флагу).
- Тесты: Spock (Groovy), MockMvc, ArchUnit (проверка правил архитектуры), GreenMail (почта), интеграционные тесты с PostgreSQL.

Точка входа: `J/HelpdeskApplication.java:7-12`.

---

## 2. Общая картина

Как читать: слева направо идёт запрос клиента; сплошные стрелки это обычная синхронная работа, пунктирные это асинхронные и плановые части, которые работают сами по себе.

```mermaid
flowchart LR
    Client["Клиент: браузер или Postman"] --> Filters["Фильтры безопасности: RequestId, JsonBodySize, JWT, PasswordChangeRequired"]
    Filters --> Controllers["Контроллеры REST"]
    Controllers --> Services["Сервисы: бизнес-правила"]
    Services --> Repos["Репозитории JPA и SQL"]
    Repos --> DB[("PostgreSQL")]
    Services -. "публикуют доменные события" .-> Events["События Spring"]
    Events -. "после коммита, асинхронно" .-> Listener["NotificationEventListener"]
    Listener --> NotifSvc["NotificationService"]
    NotifSvc --> DB
    NotifSvc -->|"строка email_outbox"| Outbox[("Таблица email_outbox")]
    Outbox -. "каждые 15 секунд" .-> Sender["EmailOutboxSender"]
    Sender --> SMTP["SMTP-сервер"]
    Jobs["Плановые задачи: SLA-монитор, автозакрытие, очистка журнала"] -.-> Services
    Services --> Files["Файлы вложений на диске"]
```

Главная идея: сервис меняет данные и в конце публикует событие ("заявка создана"). Уведомления рождаются уже после успешной фиксации транзакции и в отдельном потоке, поэтому сбой почты не ломает основную операцию. Письма не отправляются сразу: они кладутся в таблицу-очередь (outbox), а отдельная задача отправляет их с повторами.

Слои внутри модуля везде одинаковые: `controller` (HTTP), `service` (правила), `repository` (доступ к данным), `entity` (таблицы), `dto` (формы запросов и ответов).

---

## 3. Модули (пакеты)

Все модули лежат в `J/`. Правила взаимодействия проверяет архитектурный тест `src/test/java/com/helpdesk/architecture/ArchitectureRulesTest.java`.

| Модуль | Простыми словами | Ключевые классы |
|---|---|---|
| `admin` | Админская панель: настройки, матрица приоритетов, справочники, календарь, пользователи, шаблоны писем, очередь писем, журнал безопасности. Сама логика часто лежит в других модулях, здесь контроллеры | `AdminSettingsController`, `SettingsService`, `PriorityMatrixService`, `AppSetting` |
| `attachment` | Вложения к заявке: загрузка, список, скачивание, удаление. Файлы лежат на диске | `AttachmentController`, `AttachmentService`, `FileStorage`, `AttachmentFiles` |
| `audit` | Журнал событий безопасности (неудачные входы, блокировки, отказы) и ночная чистка | `SecurityEventService`, `SecurityEventCleanupJob`, `SecurityEvent` |
| `auth` | Вход, "кто я", смена пароля, выпуск и проверка JWT, блокировка после неудач | `AuthService`, `JwtService`, `LoginAttemptService`, `JwtAuthenticationFilter`, `PasswordChangeRequiredFilter` |
| `catalog` | Справочники: категории (дерево, SLA, приоритет по умолчанию) и группы исполнителей | `CategoryService`, `GroupService`, `Category`, `ExecutorGroup` |
| `common` | Общее: настройки безопасности, асинхронность, часы, доменные события, обработка ошибок, фильтры, пагинация | `SecurityConfig`, `AsyncConfig`, `GlobalExceptionHandler`, `common/event/*` |
| `notification` | Уведомления внутри системы и очередь писем: слушатели событий, шаблоны, отправщик | `NotificationEventListener`, `NotificationService`, `EmailOutboxSender`, `TemplateRenderer` |
| `report` | Статистика по заявкам: сводка, сравнение периодов, выгрузка в xlsx | `ReportService`, `ReportAggregator`, `ReportWorkbookBuilder`, `ReportSummaryCache` |
| `routing` | Автоподбор исполнителя: наименее загруженный из групп категории | `RoutingService`, `LoadBalancedRoutingStrategy`, `RoutingRepository` |
| `sla` | Рабочий календарь, расчёт сроков SLA, периодический контроль предупреждений и нарушений | `CalendarService`, `SlaCalculator`, `WorkingTimeCalculator`, `SlaMonitoringService` |
| `ticket` | Ядро: заявки, машина статусов, действия (назначить, классифицировать, эскалировать, оценить), комментарии, история, автозакрытие | `TicketService`, `TicketActionService`, `TicketStatusMachine`, `CommentService`, `TicketAccessPolicy`, `AutoCloseJob` |
| `user` | Пользователи: создание, правка, сброс пароля, поиск для сотрудников, первый администратор при старте | `UserAdminService`, `UserLookupService`, `AdminBootstrapRunner`, `User` |

### Зависимости между модулями

Как читать: стрелка "A -> B" значит, что A использует классы B. Схема упрощённая и составлена по описанию потоков в разделе 5, а не по полному анализу импортов. Точные запреты смотрите в `ArchitectureRulesTest`.

```mermaid
flowchart TD
    ticket --> routing
    ticket --> sla
    ticket --> catalog
    ticket --> user
    ticket --> attachment
    ticket -. "события" .-> common
    sla -. "события" .-> common
    notification -. "слушает события" .-> common
    notification --> user
    routing --> catalog
    routing --> user
    auth --> user
    auth --> audit
    admin --> catalog
    admin --> user
    admin --> sla
    admin --> notification
    admin --> audit
    report --> ticket
    attachment --> ticket
```

Важная особенность: модуль `notification` не вызывается из `ticket` напрямую. Они общаются через события из `common/event`, поэтому связаны слабо. Заявка в БД ссылается на пользователя, группу и категорию обычными числовыми id, без `@ManyToOne` (`J/ticket/entity/Ticket.java`).

---

## 4. Модель данных

Как читать: прямоугольник это таблица, линия это связь; `||--o{` значит "один ко многим". Связи заявки с пользователями и справочниками логические (по id), настоящих внешних ключей между всеми таблицами может не быть, смотрите миграции `src/main/resources/db/migration/V2..V9`.

```mermaid
erDiagram
    USERS ||--o{ USER_GROUP : "состоит в"
    EXECUTOR_GROUP ||--o{ USER_GROUP : "включает"
    EXECUTOR_GROUP ||--o{ CATEGORY_GROUP : "обслуживает"
    CATEGORY ||--o{ CATEGORY_GROUP : "обслуживается"
    CATEGORY ||--o{ CATEGORY : "родитель"
    USERS ||--o{ TICKET : "создаёт и исполняет"
    CATEGORY ||--o{ TICKET : "классифицирует"
    EXECUTOR_GROUP ||--o{ TICKET : "ведёт"
    TICKET ||--o{ COMMENT : "имеет"
    TICKET ||--o{ TICKET_STATUS_HISTORY : "имеет"
    TICKET ||--o{ TICKET_EVENT : "имеет"
    TICKET ||--o{ ATTACHMENT : "имеет"
    COMMENT ||--o{ ATTACHMENT : "прикладывается к"
    USERS ||--o{ NOTIFICATION : "получает"
    TICKET ||--o{ NOTIFICATION : "о"
    USERS ||--o{ EMAIL_OUTBOX : "адресат"
    TICKET ||--o{ EMAIL_OUTBOX : "о"
    NOTIFICATION_TEMPLATE ||--o{ EMAIL_OUTBOX : "по шаблону"
    USERS ||--o{ SECURITY_EVENT : "субъект"
```

Таблицы без связей на схеме (самостоятельные): `app_setting`, `priority_matrix`, `work_schedule`, `calendar_exception`, `ticket_number_counter`.

| Таблица | Сущность | Смысл простыми словами |
|---|---|---|
| `users` | `J/user/entity/User.java` | Учётная запись: логин, хэш пароля, роль, активность. `tokenVersion` это "номер версии пропуска": увеличили, и все выданные токены перестали работать. `mustChangePassword` требует сменить пароль |
| `user_group` | связь в `User` | Кто в каких группах исполнителей |
| `category` | `J/catalog/entity/Category.java` | Тип проблемы. Есть родитель (дерево), минуты SLA на реакцию и решение, приоритет по умолчанию |
| `executor_group` | `J/catalog/entity/ExecutorGroup.java` | Команда исполнителей |
| `category_group` | связь в `ExecutorGroup` | Какая группа какие категории обслуживает |
| `ticket` | `J/ticket/entity/Ticket.java` | Сама заявка: номер `YYYYMMDD-NNNN`, статус, приоритет, исполнитель, группа, сроки SLA, оценка. `version` защищает от одновременной правки (оптимистичная блокировка) |
| `ticket_number_counter` | через `TicketNumberGenerator` | Счётчик номеров по дням |
| `comment` | `J/ticket/entity/TicketComment.java` | Комментарий; флаг `internal` значит "виден только сотрудникам" |
| `ticket_status_history` | `TicketStatusHistory.java` | Кто и когда сменил статус с какого на какой |
| `ticket_event` | `TicketEvent.java` | Журнал событий заявки (смена исполнителя, эскалация, SLA, оценка) со старым и новым значением |
| `attachment` | `J/attachment/entity/Attachment.java` | Метаданные файла; `storageKey` (UUID) указывает на файл на диске |
| `notification` | `J/notification/entity/Notification.java` | Внутреннее уведомление пользователю, есть признак прочтения |
| `email_outbox` | `EmailOutbox.java` | Очередь писем: статус, число попыток, время следующей попытки, ошибка |
| `notification_template` | `NotificationTemplate.java` | Шаблон темы и текста по коду `NotificationType`, можно включать и выключать |
| `app_setting` | `J/admin/entity/AppSetting.java` | Настройки ключ-значение, меняются админом |
| `priority_matrix` | без JPA-сущности, `PriorityMatrixRepository` | Таблица "влияние x срочность = приоритет" |
| `work_schedule` | `J/sla/entity/WorkScheduleDay.java` | Рабочие часы по дням недели |
| `calendar_exception` | `CalendarException.java` | Исключения: праздники, особые рабочие дни |
| `security_event` | `J/audit/entity/SecurityEvent.java` | Журнал безопасности |

Перечисления в БД и коде: роли, статусы заявки (`NEW`, `IN_PROGRESS`, `AWAITING_REQUESTER`, `RESOLVED`, `CLOSED`, `CANCELLED`), приоритеты, уровни влияния (миграция `V1__create_enums.sql`). Начальные данные: `V10__seed_reference_data.sql`, `V11__seed_categories.sql`; в `V12` добавлена колонка `email_outbox.template_code`.

---

## 5. Основные потоки

### 5.1 Вход и JWT

Простыми словами: пользователь шлёт логин и пароль, получает токен (подписанный "пропуск"). Дальше каждый запрос идёт с заголовком `Authorization: Bearer <токен>`, а сервер ничего о сессиях не помнит.

Как читать: время идёт сверху вниз, стрелки это вызовы.

```mermaid
sequenceDiagram
    participant C as Клиент
    participant AC as AuthController
    participant AS as AuthService
    participant LA as LoginAttemptService
    participant JS as JwtService
    participant DB as PostgreSQL
    C->>AC: POST /api/auth/login
    AC->>AS: login
    AS->>LA: checkNotLocked
    LA-->>AS: ok или 429 с событием LOGIN_LOCKED
    AS->>DB: найти пользователя по логину
    AS->>AS: сверить пароль, при неизвестном логине сверка с фиктивным хэшем
    alt пароль неверный
        AS-->>C: 401 INVALID_CREDENTIALS и событие LOGIN_FAILURE
    else верный
        AS->>DB: обновить lastLoginAt
        AS->>JS: выпустить токен
        JS-->>C: токен и данные пользователя
    end
    C->>C: следующие запросы с Bearer токеном
```

Шаги:
1. `J/auth/controller/AuthController.java:28-31`: эндпоинт открыт для всех (`J/common/config/SecurityConfig.java:49`).
2. `J/auth/service/AuthService.java:47-71` (транзакция не откатывается при `ApiException`, чтобы журнал сохранился): проверка блокировки `:50`, поиск и сверка пароля `:56`, фиктивный хэш для неизвестного логина `:59` (чтобы по времени ответа нельзя было угадать существующие логины), неудача `:64-66`, успех `:68-69`.
3. Блокировка: `J/auth/service/LoginAttemptService.java:15-16` (5 неудач за 15 минут), проверка `:28-42`, событие `LOGIN_LOCKED` на `:40`.
4. Выпуск токена: `AuthService.java:106-108` -> `J/auth/service/JwtService.java:46-56`. Срок жизни из `security.jwt.expiration`, секрет не короче 32 байт (`:38`). В токене: логин, id, роль, версия.
5. На каждом запросе `J/auth/security/JwtAuthenticationFilter.java:50-68`: разбор Bearer `:52`; просрочен (`TOKEN_EXPIRED`) или испорчен (`UNAUTHORIZED`), оба случая пишутся как `TOKEN_REJECTED` (`:54`, `:72-74`); пользователь должен существовать, быть активным, а `tokenVersion` в БД совпасть с версией в токене (`:59-61`); затем кладётся в `SecurityContext` (`:67`).
6. Порядок фильтров: JWT-фильтр стоит перед `UsernamePasswordAuthenticationFilter`, `PasswordChangeRequiredFilter` после `AuthorizationFilter` (`SecurityConfig.java:62-65`).
7. Если `mustChangePassword`, фильтр `J/auth/security/PasswordChangeRequiredFilter.java:28` пропускает только разрешённый список (`:36`).
8. Смена пароля: `AuthController.java:39-42` -> `AuthService.java:78-92`. Неверный текущий пароль даёт 422 `INVALID_CURRENT_PASSWORD` (`:82-84`); `tokenVersion++` (`:88`) отзывает все старые токены; событие `PASSWORD_CHANGED` (`:90`).
9. Админ при смене роли или деактивации пользователя и при сбросе пароля тоже повышает `tokenVersion` (`J/user/service/UserAdminService.java:151`, `:169`).

### 5.2 Создание заявки и маршрутизация

Простыми словами: заявка проверяется, получает номер, приоритет и сроки SLA, затем система пытается сразу выбрать исполнителя. После фиксации в БД уходят уведомления.

```mermaid
sequenceDiagram
    participant C as Клиент
    participant TC as TicketController
    participant TS as TicketService
    participant SLA as SlaCalculator
    participant R as RoutingService
    participant DB as PostgreSQL
    participant L as NotificationEventListener
    C->>TC: POST /api/tickets
    TC->>TS: create
    TS->>TS: проверить название, описание, категорию
    TS->>TS: выбрать приоритет: запрос, иначе категория, иначе MEDIUM
    TS->>DB: получить номер из ticket_number_counter
    TS->>SLA: рассчитать сроки по рабочему календарю
    TS->>DB: сохранить заявку со статусом NEW
    TS->>R: route
    R->>DB: блокировка кандидатов и подсчёт нагрузки
    R-->>TS: исполнитель и группа или пусто
    TS-->>TC: TicketCreatedEvent
    TC-->>C: 201 с заявкой
    TS-)L: после коммита, асинхронно
```

Шаги:
1. `J/ticket/controller/TicketController.java:91-95` -> `ticketService.create`.
2. Определение автора и проверки: `J/ticket/service/TicketService.java:97-122` (название 3-255 символов, описание 1-2000, неизвестная категория даёт ошибку валидации).
3. Неактивная категория даёт 422 `CATEGORY_INACTIVE`: `TicketService.java:123-125` (`selectable` на `:159`).
4. Приоритет: из запроса, иначе по умолчанию категории, иначе `MEDIUM`: `:127-133`.
5. Сборка заявки со статусом `NEW` и номером: `:135-143`; номер формирует `J/ticket/service/TicketNumberGenerator.java:16-17,30-36`.
6. Сроки SLA: `:146-150` через `J/sla/service/SlaCalculator.java` и рабочий календарь `J/sla/service/CalendarService.java`.
7. Сохранение: `:151`.
8. Автомаршрутизация: `:152` -> `J/routing/service/RoutingService.java:32-51`. Стратегия `LoadBalancedRoutingStrategy.java:35-50`: кандидаты блокируются в БД (`:45`), считается нагрузка (`:50`); группа берётся у категории, а при отсутствии у родительской (`:64-69`); проверка блокировки исполнителя `RoutingService.java:44`; запись `lastAssignedAt` `:51`. Лимит одновременных заявок на человека задаёт `app.routing.max-assignments` (по умолчанию 10).
9. Событие `TicketCreatedEvent`: `TicketService.java:154`. После коммита его принимает `J/notification/service/NotificationEventListener.java:35` -> `NotificationService.java:95-105` (заявитель, операторы, исполнитель или исполнители группы).

### 5.3 Машина статусов

Простыми словами: у заявки жизненный цикл, и "перепрыгнуть" этапы нельзя. Допустимые переходы заданы таблицей, а кто именно может сделать переход, определяют отдельные правила по ролям.

Как читать: кружки это статусы, стрелки это разрешённые переходы. `CLOSED` и `CANCELLED` конечные.

```mermaid
stateDiagram-v2
    [*] --> NEW
    NEW --> IN_PROGRESS
    NEW --> CANCELLED
    IN_PROGRESS --> AWAITING_REQUESTER
    IN_PROGRESS --> RESOLVED
    IN_PROGRESS --> CANCELLED
    AWAITING_REQUESTER --> IN_PROGRESS
    RESOLVED --> IN_PROGRESS : переоткрытие
    RESOLVED --> CLOSED : вручную или автозакрытие
    CLOSED --> [*]
    CANCELLED --> [*]
```

Кто какой переход делает (`J/ticket/service/TicketStatusMachine.java:39-49`), "сотрудник" это OPERATOR, EXECUTOR, ADMIN, "менеджер" это роли управления, "владелец" это заявитель:

| Из статуса | Правило |
|---|---|
| `NEW` -> `IN_PROGRESS` | сотрудник |
| `NEW` -> `CANCELLED` | менеджер или владелец |
| `IN_PROGRESS` -> `CANCELLED` | менеджер |
| `IN_PROGRESS` -> остальные | сотрудник |
| `AWAITING_REQUESTER` -> `IN_PROGRESS` | сотрудник |
| `RESOLVED` -> любой | менеджер или владелец |
| `CLOSED`, `CANCELLED` | никто |

Точные определения сотрудника и менеджера смотрите в `J/ticket/service/TicketAccessPolicy.java` (методы `isStaff`, `isManager`, `isOwner`).

```mermaid
flowchart TD
    A["PATCH /api/tickets/id/status"] --> B{"Статус указан?"}
    B -- нет --> E1["400"]
    B -- да --> C{"Заявка видна и версия совпала?"}
    C -- нет --> E2["404 или конфликт версий"]
    C -- да --> D{"Переход есть в матрице?"}
    D -- нет --> E3["422 INVALID_STATUS_TRANSITION"]
    D -- да --> F{"Роль или владелец подходят?"}
    F -- нет --> E4["403"]
    F -- да --> G{"Обязательные поля: resolution, comment?"}
    G -- нет --> E5["422 RESOLUTION_REQUIRED или COMMENT_REQUIRED"]
    G -- да --> H["Записать комментарий и историю, обновить даты"]
    H --> I["Опубликовать TicketStatusChangedEvent"]
```

Шаги (`J/ticket/service/TicketActionService.java`, метод `changeStatus`):
1. `TicketController.java:103-106` -> `changeStatus`.
2. Пустой статус даёт 400: `:86-90`.
3. Видимость заявки и проверка версии (оптимистичная блокировка): `:91-93`.
4. Матрица: `:95-97` (иначе 422 `INVALID_STATUS_TRANSITION`); сама матрица `TicketStatusMachine.java:16-22`.
5. Права по роли или владельцу, иначе 403: `:98-100`.
6. Проверка длин текстов: `:101-102`.
7. Для `RESOLVED` нужна резолюция (422 `RESOLUTION_REQUIRED`): `:105-107`.
8. Комментарий обязателен для `AWAITING_REQUESTER`, для отмены не владельцем на стороне заявителя и для переоткрытия `RESOLVED` -> `IN_PROGRESS` (422 `COMMENT_REQUIRED`): `:108-114`.
9. Самоназначение, когда неназначенный оператор или исполнитель берёт `NEW` -> `IN_PROGRESS`: `:116-119`, эффекты (исполнитель, `lastAssignedAt`, событие `ASSIGNEE_CHANGED`): `:123-128`.
10. Запись комментария и строки истории: `:120-122`.
11. `RESOLVED`: резолюция, `resolvedAt`, `autoCloseAt`, отметка нарушения SLA решения: `:129-136`.
12. `RESOLVED` -> `CLOSED`: `closedAt`, сброс `autoCloseAt`: `:137-140`.
13. Переоткрытие `RESOLVED` -> `IN_PROGRESS`: сброс `resolvedAt` и `autoCloseAt`: `:141-144`.
14. Установка статуса, фиксация первого ответа, формирование DTO: `:145-147`.
15. Событие `TicketStatusChangedEvent`: `:148` -> `NotificationEventListener.java:47` -> `NotificationService.java:121-138`. Заявитель получает шаблон для `RESOLVED`, `CLOSED` или общий; письмо о смене статуса откладывается на 60 секунд (`NotificationService.java:56,259`).
16. Автозакрытие: см. 5.8.

### 5.4 Назначение, классификация, эскалация, оценка

Простыми словами: четыре отдельных действия над заявкой, каждое пишет событие в журнал заявки.

```mermaid
flowchart LR
    Assign["PATCH assignee"] --> TAS["TicketActionService.assign"]
    Classify["PATCH classification"] --> TAC["TicketActionService.classify"]
    Escalate["POST escalate, только ADMIN"] --> TAE["TicketActionService.escalate"]
    Rate["POST rating"] --> TAR["TicketActionService.rate"]
    TAS --> EvA["TicketAssignedEvent"]
    TAC --> Reroute["RoutingService.route повторно"]
    TAE --> EvE["TicketEscalatedEvent"]
    TAR --> Rated["событие RATED в ticket_event"]
```

Шаги:
1. Назначение: `TicketController.java:109-112` -> `TicketActionService.java:152-196`; история и события `:180`, `:188`; публикация `TicketAssignedEvent` `:351-355` -> `NotificationEventListener.java:41` -> `NotificationService.java:107-119`.
2. Классификация (категория, приоритет, влияние, срочность): `TicketController.java:115-118` -> `TicketActionService.java:198-265`; события `:242`, `:247`; повторная маршрутизация `:257`.
3. Эскалация: доступ только ADMIN (`SecurityConfig.java:52`); `TicketController.java:121-124` -> `TicketActionService.java:267-284` (событие `ESCALATED` `:280`, публикация `:282`); уведомление `NotificationEventListener.java:59` -> `NotificationService.java:153-163` (активные OPERATOR, EXECUTOR, ADMIN).
4. Оценка: `TicketController.java:127-130` -> `TicketActionService.java:286-312`. Повторная оценка даёт 409 `ALREADY_RATED` (`:296-297`); сохранение оценки и комментария `:306-307`; событие `RATED` `:309`.

### 5.5 Комментарии

Простыми словами: комментарии бывают публичные и внутренние. Внутренние видят только сотрудники.

```mermaid
sequenceDiagram
    participant C as Клиент
    participant TC as TicketController
    participant CS as CommentService
    participant AP as TicketAccessPolicy
    participant DB as PostgreSQL
    C->>TC: POST /api/tickets/id/comments
    TC->>CS: add
    CS->>AP: можно ли видеть заявку и писать внутренний комментарий
    CS->>DB: сохранить комментарий
    CS-)CS: опубликовать CommentAddedEvent
    TC-->>C: комментарий
```

Шаги:
1. `TicketController.java:138-142` -> `J/ticket/service/CommentService.java:73-115` (метод `add`, транзакционный).
2. Видимость внутренних комментариев: `J/ticket/service/TicketAccessPolicy.java:39` (`commentVisible`).
3. Событие `CommentAddedEvent`: `CommentService.java:115` -> `NotificationEventListener.java:53` -> `NotificationService.java:140-151` (заявитель уведомляется только о неинтеренных комментариях).
4. Чтение: `GET /api/tickets/{id}/comments` (`TicketController.java:133`), история статусов `:145`, журнал событий `:150`.

### 5.6 Вложения

Простыми словами: файл не хранится в БД. В БД лежит запись с именем, размером и случайным ключом (UUID), а сам файл лежит на диске в каталоге `ATTACHMENTS_DIR`.

```mermaid
sequenceDiagram
    participant C as Клиент
    participant AC as AttachmentController
    participant AS as AttachmentService
    participant FS as FileStorage
    participant DB as PostgreSQL
    C->>AC: POST /api/tickets/id/attachments, multipart
    AC->>AS: upload
    AS->>AS: проверить размер и расширение
    AS->>FS: записать файл под ключом UUID
    AS->>DB: сохранить запись attachment
    AC-->>C: данные вложения
    C->>AC: GET /api/attachments/id/content
    AC->>AS: открыть содержимое
    AS->>FS: прочитать файл
    AC-->>C: поток файла
```

Шаги:
1. Загрузка: `J/attachment/controller/AttachmentController.java:40` -> `J/attachment/service/AttachmentService.java`. Лимит размера и разрешённые расширения берутся из `app.attachments.*` и `spring.servlet.multipart` в `application.yml`.
2. Хранение: `J/attachment/service/FileStorage.java:27-33` (корень `ATTACHMENTS_DIR`, имя это UUID; в проекте файлы раскладываются по `год/месяц`).
3. Список `:53`, скачивание `:58`, удаление `:69`; для удаления используется `TicketAccessPolicy.canDeleteAttachment` (`TicketAccessPolicy.java:43`).
4. Размер JSON-тела ограничивает `J/common/web/JsonBodySizeFilter.java` (для JSON-запросов, не для файлов).

### 5.7 Контроль SLA

Простыми словами: у заявки два срока, на первую реакцию и на решение, посчитанные по рабочему календарю (ночи и праздники не идут в счёт). Раз в минуту задача проверяет, не пора ли предупредить или объявить нарушение.

```mermaid
flowchart TD
    T["Таймер: каждые app.sla.check-interval, по умолчанию 60 секунд"] --> Q["SQL: найти заявки у порога предупреждения или просрочки"]
    Q --> M["Проставить отметки warned и breached в ticket"]
    M --> E["Записать строки ticket_event"]
    E --> P1["SlaWarningEvent"]
    E --> P2["SlaBreachedEvent"]
    E --> P3["SlaDigestEvent: сводка для операторов"]
    P1 --> N["NotificationEventListener -> NotificationService"]
    P2 --> N
    P3 --> N
```

Шаги:
1. Тик: `J/sla/service/SlaMonitoringService.java:76-78`.
2. Отметки предупреждений и нарушений в SQL и строки `TicketEvent`: `:33-60`, `:81-86`, `:103-112`.
3. События: `:89` (предупреждение), `:91` (нарушение), `:99` (дайджест) -> слушатели `NotificationEventListener.java:65,71,77` -> `NotificationService.java:164-190`.
4. Расчёт сроков при создании: `J/sla/service/SlaCalculator.java`, `WorkingTimeCalculator.java`, `CalendarService.java` (расписание и исключения администратор меняет через `/api/admin/calendar/**`).

### 5.8 Автозакрытие

Простыми словами: решённая заявка не висит вечно. Если заявитель не возразил к сроку `autoCloseAt`, заявка закрывается сама.

```mermaid
flowchart LR
    Tick["Каждые 5 минут"] --> Sel["SQL: заявки RESOLVED с autoCloseAt в прошлом"]
    Sel --> Close["Статус CLOSED, closedAt"]
    Close --> Ev["TicketStatusChangedEvent"]
    Ev --> Notif["Уведомление заявителю"]
```

Шаги: `J/ticket/service/AutoCloseJob.java:46-65` (запрос `:24`, публикация события `:61`). Для быстрого поиска в миграции `V4__create_tickets.sql` есть частичный индекс по `auto_close_at` среди `RESOLVED`.

### 5.9 Уведомления и очередь писем

Простыми словами: событие превращается в запись внутреннего уведомления и в письмо. Письмо сначала попадает в таблицу `email_outbox`, а затем отдельная задача отправляет его по SMTP с повторами при сбоях. Если SMTP недоступен, это не ломает работу с заявками.

```mermaid
sequenceDiagram
    participant S as Сервис заявок
    participant L as NotificationEventListener
    participant N as NotificationService
    participant DB as PostgreSQL
    participant J as EmailOutboxSender
    participant M as SMTP
    S-)L: событие после коммита, асинхронно
    L->>N: ticketCreated, statusChanged и т.д.
    N->>DB: найти шаблон, проверить enabled
    N->>N: подставить переменные
    N->>DB: строка notification
    N->>DB: строка email_outbox, PENDING
    loop каждые 15 секунд
        J->>DB: взять до 50 писем, аренда 10 минут
        J->>M: отправить
        alt успех
            J->>DB: статус SENT
        else сбой
            J->>DB: attempts плюс 1, следующая попытка позже
        end
    end
```

Шаги:
1. Слушатели: `J/notification/service/NotificationEventListener.java`, каждый метод помечен `@Async("notificationExecutor")` и `@TransactionalEventListener(AFTER_COMMIT)`. Пул `notificationExecutor` имеет один поток и очередь 10000, при переполнении срабатывает `LoggingDiscardPolicy` (событие теряется с записью в лог): `J/common/config/AsyncConfig.java:13-19`.
2. Поиск шаблона, проверка `enabled`, подстановка переменных, раздача по каналам: `J/notification/service/NotificationService.java:200-233` (`deliver`); внутреннее уведомление `:235-244`; письмо `:246-262` (код шаблона `:256`, отсрочка для смены статуса `:259`). Переменные шаблонов перечислены в `J/notification/entity/NotificationType.java`, подстановка в `TemplateRenderer.java`.
3. Отправщик: `J/notification/service/EmailOutboxSender.java:48-68` (раз в 15 секунд, пачка 50, аренда записей 10 минут, чтобы два экземпляра не отправили одно письмо).
4. Отправка по SMTP: `:70-78`. Если `app.mail.enabled=false`, письма не отправляются (`:40`, `:50-52`).
5. Сбой: `:80-87`: попытки +1, пауза растёт как 2^попыток минут, не более 60, после 10 попыток статус `FAILED`.
6. Ручной повтор админом: `J/admin/controller/AdminEmailOutboxController.java:44` -> `J/notification/service/EmailOutboxAdminService.java:51`.
7. Для пользователя: `GET /api/notifications` (список), `/unread-count`, `POST /{id}/read`, `/read-all` (`J/notification/controller/NotificationController.java:33-54`; логика в `InAppNotificationService`).

### 5.10 Отчёты и выгрузка

Простыми словами: аналитик выбирает период и фильтры, система считает сводку (количество, SLA, оценки, по категориям, приоритетам, исполнителям), может сравнить два периода и выгрузить в Excel. Сводка кэшируется, чтобы тяжёлый расчёт не повторялся.

```mermaid
sequenceDiagram
    participant C as Аналитик
    participant RC as ReportController
    participant P as ReportQueryParser
    participant RS as ReportService
    participant Cache as ReportSummaryCache
    participant RR as ReportRepository
    participant A as ReportAggregator
    C->>RC: GET /api/reports/summary с параметрами
    RC->>P: разобрать и проверить параметры
    RC->>RS: summary
    RS->>Cache: есть готовая сводка?
    alt в кэше
        Cache-->>RS: сводка
    else нет
        RS->>RR: загрузить строки заявок
        RS->>A: агрегировать
        A-->>RS: сводка
        RS->>Cache: сохранить
    end
    RS-->>C: JSON
```

Шаги:
1. Контроллер `J/report/controller/ReportController.java`: `GET /summary` `:33`, `GET /compare` `:41`, `GET /export` `:54`. Доступ ANALYST и ADMIN (`SecurityConfig.java:51`).
2. Разбор параметров: `J/report/service/ReportQueryParser.java`; оболочка запроса `ReportQuery.java`.
3. Логика: `ReportService.java`, агрегирование `ReportAggregator.java`, данные `ReportRepository.java`, кэш Caffeine `ReportSummaryCache.java`.
4. Выгрузка xlsx: `ReportExportService.java` -> `ReportWorkbookBuilder.java` (Apache POI).

### 5.11 Администрирование

Простыми словами: под `/api/admin/**` доступно только ADMIN. Это пульт управления справочниками, настройками и пользователями.

```mermaid
flowchart TD
    Admin["ADMIN"] --> U["Пользователи: создать, изменить, сбросить пароль"]
    Admin --> G["Группы исполнителей"]
    Admin --> Cat["Категории и SLA"]
    Admin --> S["Настройки и матрица приоритетов"]
    Admin --> Cal["Календарь: расписание и исключения"]
    Admin --> T["Шаблоны уведомлений и предпросмотр"]
    Admin --> O["Очередь писем: список и повтор"]
    Admin --> Ev["Журнал безопасности"]
```

Шаги:
1. Пользователи: `J/admin/controller/AdminUserController.java:51,63,69` -> `J/user/service/UserAdminService.java` (работа с `tokenVersion`: `:104`, `:151`, `:169`; временный пароль генерирует `TemporaryPasswordGenerator`).
2. Группы и категории: `AdminGroupController`, `AdminCategoryController` -> `J/catalog/service/GroupService.java`, `CategoryService.java`.
3. Настройки и матрица: `AdminSettingsController` -> `SettingsService.java`, `PriorityMatrixService.java`.
4. Календарь: `AdminCalendarController` -> `J/sla/service/CalendarService.java`.
5. Шаблоны: `AdminNotificationTemplateController` -> `NotificationTemplateService.java`.
6. Первый администратор при старте: `J/user/service/AdminBootstrapRunner.java:19-43`. Если активного администратора нет и заданы `ADMIN_USERNAME`, `ADMIN_PASSWORD`, `ADMIN_EMAIL`, он создаётся (`tokenVersion` 0, `:71`).

### 5.12 Запрос и обработка ошибок

Простыми словами: любая ошибка превращается в единый JSON формата ProblemDetails с кодом (например `INVALID_STATUS_TRANSITION`), чтобы фронтенд мог реагировать на код, а не на текст.

Шаги:
1. `J/common/web/RequestIdFilter.java` присваивает запросу идентификатор для логов (`traceId` в шаблоне логов `application.yml`).
2. `J/common/web/JsonBodySizeFilter.java` отсекает слишком большие JSON-тела (`RequestBodyTooLargeException`).
3. Исключения сервисов (`ApiException`) и ошибки валидации превращает в ответ `J/common/exception/GlobalExceptionHandler.java`.
4. Ошибки 401 и 403, возникшие внутри цепочки безопасности, формирует `J/common/web/ProblemResponseWriter.java` (`SecurityConfig.java:39-47`); отказ 403 пишется в журнал как `ACCESS_DENIED`.

---

## 6. Безопасность

Основная настройка: `J/common/config/SecurityConfig.java:35-68`. Приложение без сессий (stateless), CSRF, httpBasic, formLogin и logout отключены (`:35-37`), так как токен передаётся заголовком.

### Доступ к эндпоинтам

Правила проверяются сверху вниз, срабатывает первое подходящее (`SecurityConfig.java:49-61`).

| Строка | Путь | Кто допущен |
|---|---|---|
| 49 | `POST /api/auth/login` | все |
| 50 | `/api/admin/**` | ADMIN |
| 51 | `/api/reports/**` | ANALYST, ADMIN |
| 52 | `POST /api/tickets/{id}/escalate` | ADMIN |
| 53 | `/api/tickets/**`, `/api/attachments/**` | REQUESTER, OPERATOR, EXECUTOR, ADMIN (ANALYST не допущен) |
| 54 | `/api/groups`, `/api/users` | OPERATOR, EXECUTOR, ADMIN |
| 55 | `/api/priority-matrix` | OPERATOR, ADMIN |
| 56 | `/api/categories`, `/api/notifications/**` | REQUESTER, OPERATOR, EXECUTOR, ADMIN |
| 57 | остальное `/api/**` (например `/api/auth/me`, `/api/auth/change-password`) | любой аутентифицированный |
| 58-60 | `/actuator/health`, `/error`, Swagger и `/v3/api-docs` | все |
| 61 | всё остальное | никто |

Помимо URL, есть правила на уровне данных в `J/ticket/service/TicketAccessPolicy.java`: какие заявки видит пользователь, видимость внутренних комментариев (`:39`), право удалять вложения (`:43`). Например, заявитель видит свои заявки.

### JWT, блокировка и отзыв токенов

- JWT подписан секретом из `JWT_SECRET` (не менее 32 байт), срок `JWT_EXPIRATION` (по умолчанию 86400000 мс = 24 часа). Подробности в разделе 5.1.
- Блокировка входа: 5 неудач за 15 минут, затем отказ с `LOGIN_LOCKED` (`LoginAttemptService.java:15-16`).
- Отзыв: изменение `tokenVersion` делает недействительными все выданные токены пользователя. Срабатывает при смене пароля, сбросе пароля, смене роли и деактивации.
- Принудительная смена пароля: флаг `mustChangePassword` (`PasswordChangeRequiredFilter`).
- Пароли хранятся как хэш (`J/common/config/PasswordEncoderConfig.java`); при создании пользователя действует валидатор `ValidPasswordValidator`.

### События безопасности

Сохраняются в `security_event` (`J/audit/entity/SecurityEvent.java`, типы в `SecurityEventType.java`): `LOGIN_SUCCESS`, `LOGIN_FAILURE`, `LOGIN_LOCKED`, `TOKEN_REJECTED`, `ACCESS_DENIED`, `PASSWORD_CHANGED` и другие. Для каждого фиксируются логин, id, IP, метод, путь. Админ читает их через `GET /api/admin/security-events`. Ежедневно в 03:30 по `app.timezone` старые записи удаляются (`J/audit/service/SecurityEventCleanupJob.java:26-30`).

---

## 7. Фоновые задачи и слушатели событий

### Плановые задачи

Планировщик включён в `J/common/config/SchedulingConfig.java`, размер пула 3 потока (`application.yml`).

| Что | Где | Когда | Зачем |
|---|---|---|---|
| Отправка писем | `J/notification/service/EmailOutboxSender.java:48` | каждые 15 секунд после завершения предыдущего запуска | Забрать до 50 писем из очереди, отправить, при ошибке отложить |
| Автозакрытие | `J/ticket/service/AutoCloseJob.java:46-65` | каждые 5 минут | Перевести `RESOLVED` с наступившим `autoCloseAt` в `CLOSED` |
| Контроль SLA | `J/sla/service/SlaMonitoringService.java:76` | каждые `app.sla.check-interval` (по умолчанию 60 с) | Пометить предупреждения и нарушения, опубликовать события |
| Очистка журнала | `J/audit/service/SecurityEventCleanupJob.java:26` | ежедневно в 03:30 | Удалить события старше срока хранения (`:28-30`) |
| Создание админа | `J/user/service/AdminBootstrapRunner.java:19-43` | один раз при старте | Создать первого администратора, если активного нет |

### Доменные события и слушатели

События лежат в `J/common/event/`. Все слушатели находятся в `J/notification/service/NotificationEventListener.java` и асинхронно срабатывают после коммита.

| Событие | Кто публикует | Слушатель (строка) | Метод `NotificationService` |
|---|---|---|---|
| `TicketCreatedEvent` | `TicketService.java:154` | `:35 onTicketCreated` | `ticketCreated` `:95` |
| `TicketAssignedEvent` | `TicketActionService.java:354` | `:41 onTicketAssigned` | `ticketAssigned` `:107` |
| `TicketStatusChangedEvent` | `TicketActionService.java:148`, `AutoCloseJob.java:61` | `:47 onStatusChanged` | `statusChanged` `:121` |
| `CommentAddedEvent` | `CommentService.java:115` | `:53 onCommentAdded` | `commentAdded` `:140` |
| `TicketEscalatedEvent` | `TicketActionService.java:282` | `:59 onTicketEscalated` | `ticketEscalated` `:153` |
| `SlaWarningEvent` | `SlaMonitoringService.java:89` | `:65 onSlaWarning` | `slaWarning` `:164` |
| `SlaBreachedEvent` | `SlaMonitoringService.java:91` | `:71 onSlaBreached` | `slaBreached` `:172` |
| `SlaDigestEvent` | `SlaMonitoringService.java:99` | `:77 onSlaDigest` | `slaDigest` `:178` |

---

## 8. Справочник REST-эндпоинтов

Все пути начинаются с `/api`. Указан файл контроллера (в `J/`) и строка метода. Доступ см. в разделе 6.

### Авторизация (`auth/controller/AuthController.java`)

| Метод и путь | Что делает | Строка |
|---|---|---|
| `POST /auth/login` | Вход, выдача JWT | 28 |
| `GET /auth/me` | Данные текущего пользователя | 33 |
| `POST /auth/change-password` | Смена пароля | 39 |

### Заявки (`ticket/controller/TicketController.java`, база `/tickets`)

| Метод и путь | Что делает | Строка |
|---|---|---|
| `GET /tickets` | Список с фильтрами и пагинацией | 61 |
| `GET /tickets/counters` | Счётчики по статусам | 86 |
| `POST /tickets` | Создать заявку | 91 |
| `GET /tickets/{id}` | Карточка заявки | 98 |
| `PATCH /tickets/{id}/status` | Сменить статус | 103 |
| `PATCH /tickets/{id}/assignee` | Назначить исполнителя | 109 |
| `PATCH /tickets/{id}/classification` | Изменить категорию, приоритет, влияние, срочность | 115 |
| `POST /tickets/{id}/escalate` | Эскалация (ADMIN) | 121 |
| `POST /tickets/{id}/rating` | Оценка решения | 127 |
| `GET /tickets/{id}/comments` | Комментарии | 133 |
| `POST /tickets/{id}/comments` | Добавить комментарий | 138 |
| `GET /tickets/{id}/history` | История статусов | 145 |
| `GET /tickets/{id}/events` | Журнал событий | 150 |

### Вложения (`attachment/controller/AttachmentController.java`)

| Метод и путь | Что делает | Строка |
|---|---|---|
| `POST /tickets/{id}/attachments` | Загрузить файл | 40 |
| `GET /tickets/{id}/attachments` | Список вложений | 53 |
| `GET /attachments/{id}/content` | Скачать | 58 |
| `DELETE /attachments/{id}` | Удалить | 69 |

### Уведомления (`notification/controller/NotificationController.java`, база `/notifications`)

| Метод и путь | Что делает | Строка |
|---|---|---|
| `GET /notifications` | Список | 33 |
| `GET /notifications/unread-count` | Число непрочитанных | 43 |
| `POST /notifications/{id}/read` | Отметить прочитанным | 48 |
| `POST /notifications/read-all` | Прочитать все | 54 |

### Отчёты (`report/controller/ReportController.java`, база `/reports`)

| Метод и путь | Что делает | Строка |
|---|---|---|
| `GET /reports/summary` | Сводка за период | 33 |
| `GET /reports/compare` | Сравнение периодов | 41 |
| `GET /reports/export` | Выгрузка xlsx | 54 |

### Справочники для клиентов

| Метод и путь | Файл | Строка |
|---|---|---|
| `GET /categories` | `catalog/controller/CategoryController.java` | 22 |
| `GET /groups` | `catalog/controller/GroupController.java` | 22 |
| `GET /priority-matrix` | `catalog/controller/PriorityMatrixController.java` | 21 |
| `GET /users` | `user/controller/UserController.java` | 25 |

### Администрирование (все только ADMIN, база `/admin`)

| Метод и путь | Файл | Строка |
|---|---|---|
| `GET /admin/users`, `POST /admin/users` | `admin/controller/AdminUserController.java` | 40, 51 |
| `GET /admin/users/{id}`, `PUT /admin/users/{id}` | то же | 58, 63 |
| `POST /admin/users/{id}/reset-password` | то же | 69 |
| `GET`, `POST /admin/groups` | `admin/controller/AdminGroupController.java` | 32, 37 |
| `PUT`, `DELETE /admin/groups/{id}` | то же | 44, 50 |
| `GET`, `POST /admin/categories` | `admin/controller/AdminCategoryController.java` | 32, 37 |
| `PUT`, `DELETE /admin/categories/{id}` | то же | 44, 50 |
| `GET`, `PUT /admin/settings` | `admin/controller/AdminSettingsController.java` | 29, 34 |
| `GET`, `PUT /admin/priority-matrix` | то же | 39, 44 |
| `GET`, `PUT /admin/calendar/schedule` | `admin/controller/AdminCalendarController.java` | 33, 38 |
| `GET /admin/calendar/exceptions` | то же | 43 |
| `PUT`, `DELETE /admin/calendar/exceptions/{date}` | то же | 51, 57 |
| `GET /admin/notification-templates` | `admin/controller/AdminNotificationTemplateController.java` | 30 |
| `PUT /admin/notification-templates/{code}` | то же | 35 |
| `POST /admin/notification-templates/{code}/preview` | то же | 41 |
| `GET /admin/email-outbox` | `admin/controller/AdminEmailOutboxController.java` | 34 |
| `POST /admin/email-outbox/{id}/retry` | то же | 44 |
| `GET /admin/security-events` | `admin/controller/AdminSecurityEventController.java` | 28 |

Служебное: `GET /actuator/health` (единственный открытый actuator-эндпоинт). Swagger и OpenAPI включаются флагом `SWAGGER_ENABLED` (`J/common/config/OpenApiConfig.java`).

---

## 9. Конфигурация и запуск

### Файлы конфигурации

- `src/main/resources/application.yml`: основная конфигурация, значения берутся из переменных окружения.
- `src/main/resources/application-dev.yml`: профиль `dev` для разработки (демо-данные включены по умолчанию, по описанию в `docs/START.md`).
- `src/integrationTest/resources/application-test.yml`: профиль тестов.
- `.env.example`: шаблон переменных окружения (только ключи).

### Ключи окружения

| Переменная | По умолчанию | Смысл |
|---|---|---|
| `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` | нет, обязательны | Подключение к PostgreSQL |
| `JWT_SECRET` | нет, обязателен | Секрет подписи токенов, не короче 32 байт |
| `JWT_EXPIRATION` | `86400000` | Срок жизни токена, мс |
| `APP_BASE_URL` | нет, обязателен | Базовый адрес для ссылок в письмах |
| `APP_TIMEZONE` | `Europe/Moscow` | Часовой пояс приложения (чистка журнала и др.) |
| `ADMIN_USERNAME`, `ADMIN_PASSWORD`, `ADMIN_EMAIL` | пусто | Первый администратор (нужны, только если активного админа нет) |
| `MAIL_ENABLED` | `true` | Включить отправку писем |
| `MAIL_HOST`, `MAIL_PORT` | `localhost`, `25` | SMTP-сервер |
| `MAIL_USERNAME`, `MAIL_PASSWORD` | пусто | Учётные данные SMTP |
| `MAIL_SMTP_STARTTLS` | `true` | STARTTLS для SMTP |
| `MAIL_FROM` | `noreply@helpdesk.local` | Адрес отправителя |
| `MAX_ASSIGNMENTS` | `10` | Максимум одновременных заявок на исполнителя при маршрутизации |
| `SLA_CHECK_INTERVAL` | `60s` | Частота контроля SLA |
| `ATTACHMENTS_DIR` | `./data/attachments` | Каталог файлов вложений |
| `ATTACHMENT_MAX_SIZE_MB` | `10` | Максимальный размер файла |
| `ATTACHMENT_ALLOWED_EXTENSIONS` | png, jpg, jpeg, gif, webp, pdf, txt, log, csv, zip, 7z, docx, xlsx, dwg | Разрешённые расширения |
| `SWAGGER_ENABLED` | `false` | Открыть Swagger UI и api-docs |
| `APP_DEMO_DATA` | `false` | Загрузить демо-данные (`db/demo/V1000__demo_data.sql`) |
| `LOG_LEVEL` | `INFO` | Уровень логов пакета `com.helpdesk` |
| `POSTGRES_*` | см. `.env.example` | Параметры для локального поднятия БД |
| `TEST_DB_URL` | нет | БД для интеграционных тестов |

Прочее: порт сервера 8080, пул соединений Hikari 20, потоки Jetty до 250, плавное завершение (`server.shutdown: graceful`). Backend рассчитан на работу за Nginx (`forward-headers-strategy: native`, комментарий в `application.yml`).

### Как запустить

Docker: **Dockerfile и docker-compose в backend не найдены.** Контейнеризация упомянута в `docs/START.md` как будущий этап. PostgreSQL ставится и запускается вручную.

Порядок (по `docs/START.md` и `README.md`):
1. Поставить PostgreSQL 17 (подойдёт и 18) и создать базы с локалью `ru_RU.UTF-8`: `helpdesk` и `helpdesk_test`. Локаль важна для регистронезависимого поиска по кириллице. Команды `createuser` и `createdb` есть в `docs/START.md`, раздел 3.
2. Задать переменные окружения из таблицы выше (минимум `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`, `JWT_SECRET`, `APP_BASE_URL`).
3. Запустить: `./gradlew bootRun --args='--spring.profiles.active=dev'`. При старте Flyway сам накатит миграции, а Hibernate проверит соответствие схемы.
4. Администратор по `docs/START.md`: `admin` / `Admin2026` с обязательной сменой пароля при первом входе; в `dev` с демо-данными `admin` / `Demo2026`. Эти значения взяты из документации и могут устареть, проверьте `docs/START.md`.
5. Тесты: `./gradlew check` (юнит), `export TEST_DB_URL=jdbc:postgresql://localhost:5432/helpdesk_test` и `./gradlew integrationTest` (нужна БД).
6. Почта для локальной отладки: Mailpit (`MAIL_HOST=localhost MAIL_PORT=1025 MAIL_SMTP_STARTTLS=false`), интерфейс на порту 8025.
7. С фронтендом: `npm start` в `../frontend` проксирует `/api` на `localhost:8080`.

Дополнительно: Postman-коллекция `docs/postman/helpdesk.postman_collection.json`, нагрузочный план `load/helpdesk.jmx`, контракт API `docs/contract-appendix.md`, план разработки `docs/plan_backend.md`.

---

## 10. Глоссарий и шпаргалка

### Глоссарий

| Термин | Значение |
|---|---|
| Тикет, заявка | Обращение пользователя с проблемой или запросом |
| SLA | Соглашение об уровне сервиса: сроки реакции и решения |
| Первая реакция | Первый ответ сотрудника по заявке (`firstResponseAt`) |
| Эскалация | Сигнал руководству, что заявка требует внимания; доступна ADMIN |
| Маршрутизация | Автоматический выбор исполнителя и группы |
| Матрица приоритетов | Таблица "влияние x срочность -> приоритет" |
| JWT | Подписанный токен, подтверждающий личность без серверной сессии |
| `tokenVersion` | Счётчик, увеличением которого отзываются все токены пользователя |
| Outbox | Таблица-очередь писем: сначала запись в БД, потом отправка |
| Доменное событие | Сообщение внутри приложения "что-то случилось" (создана заявка и т.п.) |
| AFTER_COMMIT | Слушатель срабатывает, только если транзакция успешно зафиксирована |
| Оптимистичная блокировка | Поле `version` в заявке: параллельная правка устаревшей версии отклоняется |
| ProblemDetails | Единый формат JSON-ошибки (RFC 9457) |
| Flyway | Инструмент версионных SQL-миграций |
| Демо-данные | Тестовый набор пользователей и заявок, включается `APP_DEMO_DATA` |

### Где менять, если нужно X

| Хочу изменить | Смотреть сюда |
|---|---|
| Разрешённые переходы статусов | `J/ticket/service/TicketStatusMachine.java:16-22` |
| Кто может сделать переход | `TicketStatusMachine.java:39-49`, `TicketAccessPolicy.java` |
| Обязательные поля при смене статуса | `J/ticket/service/TicketActionService.java:105-114` |
| Правила создания заявки, длины полей | `J/ticket/service/TicketService.java:97-133` |
| Формат номера заявки | `J/ticket/service/TicketNumberGenerator.java` |
| Как выбирается исполнитель | `J/routing/service/LoadBalancedRoutingStrategy.java`, `RoutingService.java` |
| Лимит заявок на исполнителя | `MAX_ASSIGNMENTS` (`app.routing.max-assignments`) |
| Расчёт сроков SLA и рабочее время | `J/sla/service/SlaCalculator.java`, `WorkingTimeCalculator.java`, `CalendarService.java` |
| Частота проверки SLA | `SLA_CHECK_INTERVAL` |
| Срок автозакрытия | `autoCloseAt` выставляется в `TicketActionService.java:129-136`; частота задачи `AutoCloseJob.java` |
| Права по URL | `J/common/config/SecurityConfig.java:49-61` |
| Видимость заявок и комментариев | `J/ticket/service/TicketAccessPolicy.java` |
| Блокировка входа (число попыток, окно) | `J/auth/service/LoginAttemptService.java:15-16` |
| Срок и содержимое JWT | `J/auth/service/JwtService.java`, `JWT_EXPIRATION` |
| Тексты писем и уведомлений | Шаблоны в БД: `PUT /api/admin/notification-templates/{code}`; переменные в `NotificationType.java` |
| Кому уходят уведомления | `J/notification/service/NotificationService.java:95-190` |
| Повторы и паузы отправки писем | `J/notification/service/EmailOutboxSender.java:27-30,80-87` |
| Допустимые типы и размер вложений | `ATTACHMENT_*`, `J/attachment/service/AttachmentService.java` |
| Метрики и формат отчётов | `J/report/service/ReportAggregator.java`, `ReportWorkbookBuilder.java` |
| Новая таблица или колонка | Новый файл `src/main/resources/db/migration/V13__...sql` и поле в сущности (иначе `ddl-auto: validate` не даст стартовать) |
| Срок хранения журнала безопасности | `J/audit/service/SecurityEventCleanupJob.java:28-30` |
| Формат ошибок API | `J/common/exception/GlobalExceptionHandler.java`, `ProblemDetails.java` |
| Новое доменное событие | Класс в `J/common/event/`, публикация в сервисе, метод в `NotificationEventListener`, новый код в `NotificationType` и шаблон в миграции |
