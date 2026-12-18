# План реализации серверной части (plan_backend.md)

Система: «Helpdesk» - информационная система приема и анализа заявок технической поддержки (ВКР, ООО «Стройэксперт»).
Этот документ заменяет `../plan_backend.md`. Пути в нем даны относительно `backend/`. Парный документ: `../plan_frontend.md` (необязательная справка). Frontend (`../frontend/`) при работе над backend - справка только для чтения: не изменяется, пока пользователь явно не попросит. Источник истины по контракту - раздел 14 этого документа вместе с `contract-appendix.md` (уточнения, выявленные при разработке клиента на моке; при расхождении приоритет у приложения) и `../frontend/src/app/core/api/models.ts` и `admin-models.ts` (формы DTO, которые ожидает клиент).

## 0. Как читать метки

- `[Док N]` - факт из ВКР; N - номер строки текстовой выгрузки документа `reference/source.txt` (см. `reference/project_facts.md`), это не номер страницы Word. `[Док рис.1]`, `[Док прил.1]` - рисунок/приложение. Эти исходные файлы в пакет не входят и в проекте не найдены; метки [Док N] носят справочный характер и для разработки не нужны. Если файлы есть у пользователя, их можно положить в `docs/reference/`.
- `[Решение]` - наше решение пробела или противоречия документа (в документе этого нет или сказано по-разному).
- `[P1]` - улучшение, рекомендуемое к реализации (входит в план, недорого, высокая польза).
- `[P2]` - опциональное улучшение; делается после P0/P1, если есть время.
- Без метки - техническая деталь реализации, следующая из меток выше.
- Цифры апробации и экономики (время решения 31,2 -> 5,7 ч, 87% SLA, окупаемость, результаты нагрузочного теста 430 req/s и т.п. [Док 45, 308, 343-386]) - это результаты работы автора ВКР, а не требования к воспроизведению. Требованиями являются только НФТ [Док 157-162].

## 1. Цель и критерий готовности

Цель: серверная часть модульного монолита на Spring Boot (Java 21) + PostgreSQL 17, реализующая прием, жизненный цикл, маршрутизацию, SLA, уведомления, вложения, аналитику и администрирование заявок [Док 32, 147-155, 395], с REST API для Angular-клиента.

Готово, когда:
1. Все эндпоинты раздела 14 реализованы, описаны в OpenAPI и покрыты интеграционными тестами (раздел 18).
2. Матрица переходов (раздел 8) и матрица прав (раздел 7) проверяются автоматическими тестами по всем комбинациям.
3. Система запускается локально (`./gradlew bootRun` с локальным PostgreSQL 17), перезапуск приложения не теряет данные [Док 158]. Развертывание в Docker/Kubernetes с HTTPS [Док 162] - отложенный этап Ф11 после готовности backend (разделы 19, 21).
4. Покрытие сервисного слоя JaCoCo >= 75% строк (порог сборки) [Док 293].
5. Нагрузочный сценарий: <= 2 с на стандартные операции при 30 пользователях, >= 100 req/s [Док 157].

## 2. Объем

P0 (по документу): аутентификация JWT; пользователи и роли; категории (2 уровня); группы исполнителей; заявки, статусы, история; комментарии (публичные/внутренние); автоматическая маршрутизация; SLA (реакция/решение, предупреждение, нарушение, эскалация); автозакрытие; e-mail уведомления с шаблонами и очередью; дашборд и экспорт Excel; админ-API (учетки, сброс пароля, деактивация, роли, категории, группы, SLA, шаблоны, рабочий календарь, матрица приоритетов); журнал аутентификаций и отказов доступа; развертывание (Docker Compose/Kubernetes - отложенный этап Ф11).

P0, но в реализации ВКР отсутствовало: вложения [Док 148, 330, 406], оценка решения [Док 182, 252], шаблоны и календарь в админке [Док 155, 176].

P1 (улучшения): внутриигровые (in-app) уведомления; журнал прочих изменений заявки (назначение, категория, приоритет, SLA) - `ticket_event`; полнотекстовый поиск по заявкам и решениям (база решений) [связано с Док 168, 322]; счетчики очередей; оптимистическая блокировка; ограничение попыток входа; принудительная смена временного пароля; HTTPS в Nginx (этап Ф11); журнал действий администратора; ArchUnit-проверка слоев; Mailpit для разработки (`brew install mailpit`); скрипт резервного копирования (этап Ф11).

P2 (опционально): похожие заявки по тексту; создание заявки оператором от имени сотрудника (звонок); массовые операции (в пилоте не было [Док 330]); пауза SLA в статусе «Ожидание»; импорт производственного календаря; персональные настройки уведомлений; CI-пайплайн; экспорт списка заявок в CSV; метрики Prometheus.

Вне объема: ИИ-классификация, ruBERT, RAG [Док 137-143, 407-408] (будущее развитие по документу); интеграция с 1С [Док 102]; прием заявок по почте/телефону (документ заменяет их порталом [Док 149]); Problem/Change Management ITIL [Док 119-122]; кластер из нескольких экземпляров backend.

## 3. Противоречия и пробелы документа: принятые решения

| # | Тема | В документе | Решение | Подтвердить? |
|---|---|---|---|---|
| 1 | SLA: категория или приоритет; минуты или рабочие часы | категория, минуты [Док 188, 196, рис.1]; на каждый приоритет, рабочие часы и календарь [Док 152] | База - минуты в категории; итог = база x коэффициент приоритета (таблица настроек, по умолчанию все 1,0 - поведение как в ВКР). Минуты считаются рабочими по рабочему календарю (раздел 10) | да |
| 2 | Порог предупреждения | 80% [Док 188, 209, 249]; «например, 1 рабочий час» [Док 152]; «за час» [Док 170] | Один настраиваемый порог в процентах, по умолчанию 80% | нет |
| 3 | Получатели SLA-уведомлений | исполнитель и руководитель [Док 152]; руководитель ИТ при нарушении [Док 170]; оператору - сводка [Док 191] | Предупреждение: исполнитель (e-mail+in-app), ADMIN (in-app); если исполнителя нет - операторы. Нарушение: исполнитель + все активные ADMIN (эскалация, e-mail+in-app). Операторам - сводка за прогон планировщика. «Руководитель ИТ» = роль ADMIN [Док 176] | да |
| 4 | Приоритет | матрица Impact x Urgency [Док 124, 151]; выбор заявителем [Док 251]; MEDIUM [Док 216]; «по умолчанию для категории» [Док 166] | Порядок: явный выбор заявителя -> `category.default_priority` (необязательное поле) -> MEDIUM. Оператор задает Impact и Urgency (новые nullable-поля), приоритет вычисляется по матрице 3x3 (админ правит), либо задает приоритет напрямую | нет |
| 5 | Идентификатор | «дата + порядковый счетчик» [Док 149]; bigint автоинкремент [Док 194] | `id bigint` остается PK и в URL; добавляется `number` вида `20260609-0001` (дата по часовому поясу системы + счетчик за день) для писем и UI | да (формат) |
| 6 | Видимость для исполнителя | «ему или его группе» [Док 174]; «только назначенные» [Док 218] | Видит, где `assignee = он` ИЛИ `assigned_group` входит в его группы. Добавляется `ticket.assigned_group_id` (в ER нет), т.к. документ требует назначения на группу [Док 151, 167, 175] | нет |
| 7 | Подбор категории «по тексту» | [Док 185] vs алгоритм требует категорию [Док 219] | Без категории маршрутизация не выполняется, заявка в очереди оператора с уведомлением [Док 187]. Текстовая классификация - вне объема (будущее по документу) | нет |
| 8 | Оператор «закрывает типовые немедленно», NEW -> CLOSED запрещен | [Док 174, 167] vs [Док 123, 217] | Матрица не нарушается. В UI действие «Решить сразу» = два перехода NEW -> IN_PROGRESS -> RESOLVED (с текстом решения); закрытие - подтверждением или автозакрытием | нет |
| 9 | Запрос уточнения из «Новой» | [Док 167] vs NEW -> AWAITING запрещен [Док 217] | Уточнение запрашивается из IN_PROGRESS; UI предлагает «Принять и запросить уточнение» (два перехода) | нет |
| 10 | Возврат из «Ожидания» | «в очередь на повторную оценку» [Док 167] | Публичный комментарий заявителя в AWAITING_REQUESTER автоматически переводит в IN_PROGRESS; исполнитель сохраняется; уведомляются исполнитель (или операторы, если исполнителя нет) | нет |
| 11 | Кто отменяет | «отозвана заявителем или оператором» [Док 150] | Отмена: OPERATOR, ADMIN - из NEW и IN_PROGRESS с обязательной причиной; REQUESTER [Док 150] - только своей заявки в NEW («Отозвать»; ограничение статусом - [Решение]) | да |
| - | Пауза SLA в «Ожидании» | статус «Ожидание» - «приостановленная» [Док 123, 150]; сроки считаются от создания [Док 152, 188] | [Решение] Пауза не применяется: сроки SLA идут и в AWAITING_REQUESTER (раздел 10); пауза - [P2] настройкой | да |
| - | Закрытие по истечении срока ожидания ответа | оператор «закрывает заявки по истечении срока ожидания ответа» [Док 183]; из AWAITING_REQUESTER разрешен только переход в IN_PROGRESS [Док 217]; сам срок не задан | [Решение] Матрица не меняется. Действие «Закрыть без ответа» (OPERATOR, ADMIN) = три перехода AWAITING_REQUESTER -> IN_PROGRESS -> RESOLVED (с обязательным текстом решения) -> CLOSED. Истечение срока оценивает оператор по дате перехода в «Ожидание» из истории; автоматического закрытия и настройки срока нет | да |
| - | Ручная эскалация | ADMIN может «эскалировать» [Док 176]; действие не описано (эскалация по таймеру - уведомление руководителю ИТ [Док 170]) | [Решение] `POST /api/tickets/{id}/escalate` (только ADMIN, обязательная причина): статус не меняется; внутренний комментарий, событие ESCALATED, уведомление исполнителю и операторам (раздел 11) | да |
| - | Сравнение периодов аналитиком | «сравнивает периоды» [Док 184]; способ не описан | [Решение] `GET /api/reports/compare`: сводки двух периодов из одного снимка данных (разделы 13, 14.8) | нет |
| 12 | RESOLVED -> IN_PROGRESS «если решение не принято» | [Док 169, 173, 217] | Выполняет владелец-заявитель (или OPERATOR/ADMIN со слов заявителя) с обязательным комментарием; `resolved_at` сбрасывается | нет |
| 13 | Автозакрытие | 3 рабочих дня [Док 169]; компонент не назван | Планировщик `AutoCloseJob`; срок в настройках (по умолчанию 3 рабочих дня); переход выполняет «Система» (`changed_by = NULL`) | нет |
| 14 | Оценка решения | есть в сценариях [Док 182, 252], нет в ER | Поля `rating`, `rating_comment`, `rated_at` в `ticket`; оценка 1-5, однократно, только в CLOSED | нет |
| 15 | Метрики дашборда | среднее время реакции [Док 189] нет в ReportService [Док 225-229] | Добавлено среднее время первой реакции, распределение по приоритетам и исполнителям [Док 154] | нет |
| 16 | 4 или 3 графика | [Док 209] vs [Док 233-238]; круговая диаграмма структуры по статусам [Док 190] | 4 графика: категории, динамика, SLA, статусы [Док 189-190] (данные - `byStatus`); сверх этого - график по приоритетам [P1] (см. plan_frontend) | нет |
| 17 | Админка: 4 вкладки vs шаблоны и календарь | [Док 254] vs [Док 155, 176] | API и UI для всех функций [Док 155]: пользователи, категории, группы, SLA, матрица приоритетов, календарь, шаблоны, журнал | нет |
| 19 | Windows Server 2019 vs Linux | [Док рис.3] vs [Док 162] | Цель этапа развертывания Ф11 (до него Docker не используется) - Linux-хост с Docker Engine. На Windows Server 2019 - Linux-ВМ (Hyper-V) с Docker; Linux-контейнеры на WS2019 нативно не поддерживаются | да |
| 20 | HTTPS vs только HTTP :80 | [Док 159] vs [Док 205, 275] | Nginx терминирует TLS на 443, 80 -> 301 на 443; сертификат - файлы в `nginx/certs` (корпоративный или самоподписанный) | да (откуда сертификат) |
| 21 | Вложения | требование [Док 148] vs не реализованы [Док 330] | Реализуются (раздел 12), хранение на диске (`ATTACHMENTS_DIR`; в Docker - том, этап Ф11) | нет |
| 22 | 1366x768 vs 1024 vs 768 | [Док 160, 328, 255] | см. plan_frontend: основной от 1366, корректно от 360 px, карточки <= 768 | нет |
| 30 | `findAssignee` vs `assign`; `max_assignments_per_executor` vs `MAX_ASSIGNMENTS` | [Док 213, 281, 221, 274] | `RoutingStrategy.findAssignee`; env `MAX_ASSIGNMENTS` задает значение по умолчанию настройки `routing.max_assignments_per_executor` | нет |
| 31 | Доступ к отчетам | ANALYST [Док 177]; оператору отказ [Док 287]; ADMIN не указан | `/api/reports/**`: ANALYST и ADMIN; OPERATOR, EXECUTOR, REQUESTER - 403 | да |
| N1 | Пакеты: модули vs слои | [Док 136] vs [Док 211] | Пакеты верхнего уровня по модулям, внутри - слои (раздел 5) | нет |
| N3 | Среднее время закрытия: общее или по категориям | [Док 226] vs [Док рис.4] | И общее, и по категориям | нет |
| - | Внутренние комментарии видит ADMIN? | только OPERATOR и EXECUTOR [Док 197, 253]; ADMIN видит все заявки [Док 176] | ADMIN видит внутренние комментарии | да |
| - | Время последнего назначения | правило есть [Док 220], поля нет | `users.last_assigned_at` | нет |
| - | Гонка в маршрутизации | исправлено `FOR UPDATE SKIP LOCKED` [Док 301] | `FOR UPDATE` (без SKIP LOCKED) на строки кандидатов, порядок по id: SKIP LOCKED при занятых кандидатах оставляет заявку без исполнителя. Отклонение от текста, цель та же | нет |
| - | Анализ нарушений SLA в отчете | SQL по календарным минутам [Док 228] | Отчет использует сохраненные флаги нарушения (рассчитаны по календарю), чтобы дашборд и карточка не расходились | нет |
| - | Очередь писем при недоступности SMTP | требование [Док 158], механизм не описан | Таблица-очередь `email_outbox` с повторами | нет |
| - | Тип `timestamp` в ER | [Док рис.1] | `timestamptz` (хранение моментов времени без зависимости от пояса сервера) | нет |
| - | Таблица `user` | [Док рис.1] | `users` (`user` - зарезервированное слово PostgreSQL) | нет |

## 4. Стек и версии

| Компонент | Выбор | Источник |
|---|---|---|
| Язык | Java 21 (LTS), Java toolchain 21 | [Док 52, 211] |
| Фреймворк | Spring Boot 4.x, последняя стабильная (на 2026-12-04 в Maven Central - 4.2.0; управляет версиями: Groovy 5.1.3, Spring Framework 7.1, Hibernate 7.4, Jackson 3.1, JUnit 6.1, Jetty 12.1, Flyway 12) | Boot [Док 211], версия - [Решение]: ветка 3.5 к концу 2026 вне OSS-поддержки |
| Веб-сервер | Jetty (`spring-boot-starter-webmvc` + `spring-boot-starter-jetty`, Tomcat исключен); `server.jetty.threads.max=250` | [Док 310-311] |
| БД | PostgreSQL 17, Hikari `maximum-pool-size=20` | [Док 200, 311] |
| Миграции | Flyway (`spring-boot-starter-flyway` + `org.flywaydb:flyway-database-postgresql`), `ddl-auto=validate` | [Док 200] |
| Безопасность | Spring Security, собственные `JwtService`/`JwtAuthenticationFilter`, jjwt 0.12+ (HS256), BCrypt (strength 10) | [Док 214-215]; библиотека - [Решение]; [Решение] в Ф1 принята версия jjwt 0.12.6 |
| Excel | Apache POI 5.x (`poi-ooxml`), SXSSF не нужен | [Док 239]; [Решение] Ф7: poi-ooxml 5.5.1 |
| Кэш отчетов | Caffeine напрямую (`ReportSummaryCache`), без Spring Cache | [Док 230]; механизм - [Решение] Ф7: Caffeine напрямую (ReportSummaryCache), без Spring Cache |
| Почта | `spring-boot-starter-mail` | [Док 191] |
| OpenAPI | `springdoc-openapi-starter-webmvc-ui` 3.x (последняя - 3.2.1; совместимая с Boot 4), Swagger UI `/swagger-ui/index.html` | [Док 208] |
| Прочее | Lombok, Bean Validation, Actuator (health) | Lombok [Док 296, 460]; Actuator - [Решение] |
| Сборка | Gradle 9 + Kotlin DSL (`build.gradle.kts`), Gradle Wrapper | [Док 265] |
| Тесты | Spock 2.4 (`spock-core`, `spock-spring` `2.4-groovy-5.0`) - модульные (без Spring-контекста и БД); JUnit Jupiter + `@SpringBootTest` на локальном PostgreSQL 17 (отдельная БД `helpdesk_test`, раздел 18.1) + GreenMail - интеграционные; тестовый стартер `spring-boot-starter-webmvc-test`, HTTP-клиент - `RestTestClient` (`@AutoConfigureRestTestClient`); ArchUnit [P1]; JaCoCo; JMeter; Postman. Testcontainers не используется до этапа Ф11 (Docker отложен) | [Док 281-290]; замена Testcontainers локальной БД - [Решение]. [Решение] итог spike Ф0: S1 - Spock 2.4-groovy-5.0 запускается на JUnit 6.1.3 (Groovy 5.1.3), остается для модульных тестов; S2 - spock-spring 2.4-groovy-5.0 работает с Boot 4.2 (контекст без БД), но не подключается: тесты со Spring-контекстом - на JUnit; S3 - `spring-boot-resttestclient` + `spring-boot-starter-webmvc-test` подтверждены компиляцией. [Решение] срезы `@WebMvcTest` (JUnit, без БД) входят в `check` (раздел 18.1) |
| Архитектурные тесты | ArchUnit `com.tngtech.archunit:archunit:1.5.1` (ядро, не `archunit-junit5`), правила - тест JUnit Jupiter с `rule.check(classes)` | [Решение] Ф9: движок `archunit-junit5` собран под JUnit Platform 1.x, проект на JUnit 6.1.3 |
| Покрытие | core-плагин Gradle `jacoco`, `toolVersion = "0.8.16"` | [Решение] Ф9 |

Риск: Spring Boot 4 удалил свою интеграцию Spock из-за Groovy 5 (Spring Boot 4.0 Migration Guide). `spock-core` и `spock-spring` `2.4-groovy-5.0` существуют, но `spock-core` собран против Groovy 5.0.3 и более старой JUnit Platform; совместимость `spock-spring` со Spring 7 и Spock с JUnit 6 не подтверждена. Намерение - использовать Spock и `spock-spring`; spike фазы 0 проверяет спек с `@SpringBootTest` ровно на этих версиях. Spock используется в модульных тестах без Spring-контекста; интеграционные - JUnit (допустимая документом альтернатива [Док 281]). Если спек с `@SpringBootTest` не проходит - `spock-spring` не подключается, тесты со Spring-контекстом пишутся только на JUnit. Если в фазе 0 Spock 2.4 не запускается на JUnit Platform версии из Boot 4 - модульные тесты пишутся на JUnit + Mockito. Решение фиксируется в README.

## 5. Структура репозитория и модулей

```
bug_tracker_masters/        корень проекта
  frontend/                 Angular-клиент (при работе над backend - только чтение)
  backend/                  Gradle-проект backend: build.gradle.kts, settings.gradle.kts, gradlew, src/, CLAUDE.md, README.md, .env.example, .gitignore (.env, data/, build/)
    docs/                   plan_backend.md, contract-appendix.md, START.md, postman/
    load/                   helpdesk.jmx (JMeter)
  nginx/                    конфигурация Nginx
```
`frontend/` и `backend/` лежат рядом в корне проекта; остальные пути backend в этом плане даны относительно `backend/`. Dockerfile, docker-compose, манифесты Kubernetes, `scripts/backup.sh`/`restore.sh` - этап Ф11 (раздел 19).

Пакеты `com.helpdesk` [Решение по N1]: модуль верхнего уровня, внутри слои `controller`, `service`, `repository`, `entity`, `dto` (как в [Док 211]):
- `auth` - AuthController, AuthService, JwtService, JwtAuthenticationFilter, LoginAttemptService [P1].
- `user` - UserController, UserService, UserRepository, User.
- `catalog` - CategoryController, GroupController, CategoryService, GroupService, CategoryRepository, ExecutorGroupRepository.
- `ticket` - TicketController, TicketService, TicketStatusMachine, TicketAccessPolicy, TicketSpecifications, TicketNumberGenerator, CommentService, TicketRepository, CommentRepository, StatusHistoryRepository, TicketEventRepository, AutoCloseJob ([Решение] Ф9: перенесен из sla).
- `routing` - RoutingService, RoutingStrategy, LoadBalancedRoutingStrategy [Док 213, 219].
- `sla` - SlaCalculator, SlaMonitoringService (`@Scheduled`) [Док 213], WorkingTimeCalculator, CalendarService.
- `notification` - NotificationService (`@TransactionalEventListener`), TemplateRenderer, EmailOutboxSender (`@Scheduled`), InAppNotificationController [P1].
- `attachment` - AttachmentController, AttachmentService, FileStorage.
- `report` - ReportController, ReportService, ReportExportService [Док 224-240].
- `admin` - Admin*Controller (users, categories, groups, settings, priority-matrix, calendar, templates, audit), SettingsService. Документ называет один AdminController [Док 202]; он разбит по ресурсам под общим префиксом `/api/admin`.
- `audit` - SecurityEventService, SecurityEventRepository.
- `common` - `config` (SecurityConfig [Док 202], ClockConfig, AsyncConfig, CacheConfig, OpenApiConfig), `exception` (ApiException, GlobalExceptionHandler), `event` (доменные события [Док 211]), `web` (PageResponse, RequestIdFilter).

Правила зависимостей [Док 202, 211]: controller -> service -> repository; контроллер не обращается к репозиторию; сущности не попадают в ответы (только DTO [Док 212]); модули общаются через сервисы или события. Проверка - ArchUnit-тест [P1]. [Решение] Ф9: ArchUnit (`ArchitectureRulesTest`) проверяет: controller не зависит от repository; публичные методы controller не содержат JPA-сущностей в сигнатуре; нет циклов между пакетами `com.helpdesk.<модуль>.<слой>`, кроме трех задокументированных допущений: `routing.. -> ticket..` (маршрутизация пишет события заявки); `user.service -> ticket.service` (деактивация снимает пользователя с заявок); `auth.security -> auth.service` (`JwtAuthenticationFilter` использует `JwtService`; `AuthUser` - общий принципал сервисов). Для устранения циклов `ReportTicketRow` перенесен в `report.repository`, `AutoCloseJob` - в `ticket.service`. Чтение чужих репозиториев (код Ф2-Ф8) допускается.

Время: бин `java.time.Clock` = `Clock.tickSeconds(ZoneOffset.UTC)` (моменты без долей секунды, раздел 14.1), используется всеми сервисами и планировщиками (тестируемость). Часовой пояс бизнес-правил (календарь, номер заявки, границы периодов отчета): `APP_TIMEZONE`, по умолчанию `Europe/Moscow` [Решение].

## 6. Модель данных и миграции Flyway

Каталог `src/main/resources/db/migration`, имена `V{n}__{описание}.sql`, примененные скрипты не изменяются [Док 200]. Все PK - `bigint GENERATED ALWAYS AS IDENTITY` [Док 194]. Все моменты времени - `timestamptz`. Ниже: поле - тип - ограничения - источник. Seed-миграции (V10, V11) содержат только INSERT: интеграционные тесты выполняют их повторно после очистки таблиц (раздел 18.1). Базы PostgreSQL создаются с локалью UTF-8 (`LC_CTYPE` не `C`): при `C` функции `lower()` и конфигурация `russian` не переводят кириллицу в нижний регистр - уникальность имен без учета регистра и поиск `q` перестают работать. Homebrew может инициализировать кластер с локалью C (для `postgresql@17` не подтверждено); независимо от этого базы создаются с `ru_RU.UTF-8` (команды - `docs/START.md`, раздел 3).

`V1__create_enums.sql` [Док 194-195]:
- `user_role`: REQUESTER, OPERATOR, EXECUTOR, ANALYST, ADMIN.
- `ticket_status`: NEW, IN_PROGRESS, AWAITING_REQUESTER, RESOLVED, CLOSED, CANCELLED.
- `ticket_priority`: LOW, MEDIUM, HIGH, CRITICAL (порядок объявления важен: `ORDER BY priority DESC` дает CRITICAL первым).
- `impact_level`: LOW, MEDIUM, HIGH [Решение].
- Маппинг в JPA [Решение]: на полях enum всегда `@Enumerated(EnumType.STRING)` + `@JdbcTypeCode(SqlTypes.NAMED_ENUM)` + `@Column(columnDefinition = "<тип>")` с именем типа PostgreSQL (`user_role`, `ticket_status`, `ticket_priority`, `impact_level`). Что это проходит `ddl-auto=validate`, подтверждает проверка в Ф0: `bootRun` с `validate` (V2, `users.role`); имя типа по умолчанию у NAMED_ENUM не проверено.

`V2__create_users.sql` - `users` [Док 195]:
- id; username varchar(100) NOT NULL; уникальный индекс `lower(username)`; password_hash varchar(255) NOT NULL; full_name varchar(255) NOT NULL; email varchar(255) NOT NULL, уникальный индекс `lower(email)` [Решение]; role user_role NOT NULL DEFAULT 'REQUESTER' (роль назначается при создании учетной записи [Док 173]; значение по умолчанию - [Решение]); is_active boolean NOT NULL DEFAULT true; created_at timestamptz NOT NULL DEFAULT now().
- [Решение]: updated_at timestamptz NOT NULL DEFAULT now(); last_assigned_at timestamptz NULL; token_version int NOT NULL DEFAULT 0; must_change_password boolean NOT NULL DEFAULT false [P1]; last_login_at timestamptz NULL.

`V3__create_catalog.sql`:
- `category` [Док 196]: id; name varchar(100) NOT NULL; parent_id bigint NULL REFERENCES category ON DELETE RESTRICT; sla_response_minutes int NULL CHECK (> 0); sla_resolution_minutes int NULL CHECK (> 0); [Решение] default_priority ticket_priority NULL; is_active boolean NOT NULL DEFAULT true; created_at, updated_at timestamptz NOT NULL DEFAULT now().
  - CHECK (parent_id IS NOT NULL OR (sla_response_minutes IS NOT NULL AND sla_resolution_minutes IS NOT NULL)) - у корня SLA обязателен, у подкатегории NULL = наследовать от родителя [Решение].
  - CHECK ((sla_response_minutes IS NULL) = (sla_resolution_minutes IS NULL)) - у подкатегории оба норматива заданы или оба наследуются [Решение, клиент: один флажок «Наследовать от родителя»].
  - CHECK (sla_resolution_minutes IS NULL OR sla_response_minutes IS NULL OR sla_resolution_minutes >= sla_response_minutes).
  - Уникальный индекс `(COALESCE(parent_id, 0), lower(name))`; индекс parent_id.
  - Глубина 2 уровня [Док 196] проверяется в CategoryService (родитель должен быть корнем; у категории с детьми нельзя задать родителя) -> 422 `CATEGORY_DEPTH_EXCEEDED`.
- `executor_group` [Док 197]: id; name varchar(100) NOT NULL, уникальный индекс `lower(name)`; created_at.
- `user_group` [Док 197]: user_id REFERENCES users ON DELETE CASCADE, group_id REFERENCES executor_group ON DELETE CASCADE, PK (user_id, group_id), индекс group_id.
- `category_group` [Док 197]: category_id REFERENCES category ON DELETE CASCADE, group_id REFERENCES executor_group ON DELETE CASCADE, PK (category_id, group_id), индекс group_id.

`V4__create_tickets.sql`:
- `ticket` [Док 194, рис.1]: id; title varchar(255) NOT NULL CHECK (char_length(btrim(title)) BETWEEN 3 AND 255) [Док 250]; description text NOT NULL CHECK (char_length(description) BETWEEN 1 AND 2000) [Док 250]; status ticket_status NOT NULL DEFAULT 'NEW'; priority ticket_priority NOT NULL DEFAULT 'MEDIUM'; created_at, updated_at timestamptz NOT NULL; resolved_at timestamptz NULL; resolution text NULL; requester_id bigint NOT NULL REFERENCES users; assignee_id bigint NULL REFERENCES users; category_id bigint NULL REFERENCES category.
- Добавленные [Решение]: number varchar(20) NOT NULL UNIQUE; impact, urgency impact_level NULL, CHECK ((impact IS NULL) = (urgency IS NULL)); assigned_group_id bigint NULL REFERENCES executor_group ON DELETE SET NULL; first_response_at, closed_at, auto_close_at timestamptz NULL; response_due_at, response_warning_at, resolution_due_at, resolution_warning_at timestamptz NOT NULL; response_warned_at, resolution_warned_at, response_breached_at, resolution_breached_at timestamptz NULL; rating smallint NULL CHECK (rating BETWEEN 1 AND 5); rating_comment varchar(1000) NULL; rated_at timestamptz NULL; version bigint NOT NULL DEFAULT 0 (`@Version`) [P1].
- [P1] search_vector tsvector GENERATED ALWAYS AS (to_tsvector('russian', coalesce(title,'') || ' ' || coalesce(description,'') || ' ' || coalesce(resolution,''))) STORED.
- CHECK (status <> 'RESOLVED' OR resolved_at IS NOT NULL); CHECK (status <> 'CLOSED' OR closed_at IS NOT NULL); CHECK (rating IS NULL OR status = 'CLOSED').
- Индексы [Док 308]: status, category_id, created_at, assignee_id. Дополнительно: requester_id; assigned_group_id; `(status, priority DESC, created_at)`; GIN(search_vector) [P1]; частичные `(resolution_due_at) WHERE status IN ('NEW','IN_PROGRESS','AWAITING_REQUESTER')`, `(auto_close_at) WHERE status = 'RESOLVED'`.
- `ticket_number_counter` [Решение]: day date PK, last_value int NOT NULL.

`V5__create_comments_history_events.sql`:
- `comment` [Док 197]: id; ticket_id NOT NULL REFERENCES ticket ON DELETE CASCADE; author_id NOT NULL REFERENCES users; body text NOT NULL CHECK (char_length(body) BETWEEN 1 AND 4000) [Решение: лимит]; created_at timestamptz NOT NULL; is_internal boolean NOT NULL DEFAULT false. Индекс (ticket_id, created_at).
- `ticket_status_history` [Док 197]: id; ticket_id NOT NULL REFERENCES ticket ON DELETE CASCADE; changed_by bigint NULL REFERENCES users (NULL = Система [Решение]); from_status, to_status ticket_status NOT NULL; changed_at timestamptz NOT NULL; [Решение] comment_id bigint NULL REFERENCES comment (причина/вопрос/комментарий возврата); комментарий перехода (вопрос #3, причины #2/#5, комментарий #8) создается как публичный (`is_internal=false`) комментарий автора перехода; `CommentAddedEvent` для него не публикуется (уведомляет только событие смены статуса). Индекс (ticket_id, changed_at). Создание заявки не пишется (в UI - отдельной строкой из created_at; на скриншоте у новой заявки «История пока пуста» [Док прил.3]).
- `ticket_event` [P1]: id; ticket_id NOT NULL REFERENCES ticket ON DELETE CASCADE; actor_id bigint NULL REFERENCES users; type varchar(40) NOT NULL (значения enum `TicketEventType`: AUTO_ASSIGNED, ROUTING_FAILED, ASSIGNEE_CHANGED, GROUP_CHANGED, CATEGORY_CHANGED, PRIORITY_CHANGED, SLA_WARNING, SLA_BREACHED, ATTACHMENT_ADDED, RATED, ESCALATED); old_value varchar(500) NULL; new_value varchar(500) NULL; created_at timestamptz NOT NULL. Индекс (ticket_id, created_at). [Решение] `old_value`/`new_value` - 500, а не 255: строка AUTO_ASSIGNED «ФИО (группа)» - до 358 символов.

`V6__create_settings_calendar_matrix.sql` [Решение; требования Док 152, 155, 176]:
- `app_setting`: key varchar(100) PK; value varchar(1000) NOT NULL; updated_at timestamptz NOT NULL DEFAULT now(); updated_by bigint NULL REFERENCES users.
- `priority_matrix`: impact impact_level, urgency impact_level, priority ticket_priority NOT NULL, PK (impact, urgency).
- `work_schedule`: day_of_week smallint PK CHECK (BETWEEN 1 AND 7) (ISO, 1 = понедельник); is_working boolean NOT NULL; start_time, end_time, break_start, break_end time NULL; CHECK (NOT is_working OR (start_time IS NOT NULL AND end_time IS NOT NULL AND start_time < end_time)); CHECK ((break_start IS NULL) = (break_end IS NULL)); CHECK (break_start IS NULL OR (start_time <= break_start AND break_start < break_end AND break_end <= end_time)).
- `calendar_exception`: date date PK; is_working boolean NOT NULL; start_time, end_time, break_start, break_end time NULL (те же CHECK); description varchar(255) NULL. Праздник - `is_working=false`; перенесенный рабочий день - `is_working=true` с часами.

`V7__create_notifications.sql`:
- `notification_template` [Док 153]: code varchar(50) PK; name varchar(255) NOT NULL; subject varchar(255) NOT NULL; body text NOT NULL CHECK (char_length(body) <= 10000); is_enabled boolean NOT NULL DEFAULT true; updated_at timestamptz NOT NULL DEFAULT now(); updated_by bigint NULL REFERENCES users.
- `email_outbox` [Док 158; Решение]: id; recipient_user_id bigint NULL REFERENCES users ON DELETE SET NULL; recipient_email varchar(255) NOT NULL; subject varchar(255) NOT NULL; body text NOT NULL; ticket_id bigint NULL REFERENCES ticket ON DELETE SET NULL; status varchar(10) NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING','SENT','FAILED')); attempts int NOT NULL DEFAULT 0; next_attempt_at timestamptz NOT NULL DEFAULT now(); last_error varchar(1000) NULL; created_at timestamptz NOT NULL DEFAULT now(); sent_at timestamptz NULL. Частичный индекс (next_attempt_at) WHERE status = 'PENDING'.
- `notification` (in-app) [P1]: id; user_id NOT NULL REFERENCES users ON DELETE CASCADE; ticket_id NULL REFERENCES ticket ON DELETE CASCADE; type varchar(50) NOT NULL (код шаблона); title varchar(255) NOT NULL; body varchar(1000) NOT NULL; created_at timestamptz NOT NULL; read_at timestamptz NULL. Индекс (user_id, created_at DESC), частичный (user_id) WHERE read_at IS NULL.

`V8__create_attachments.sql` [Док 148; Решение]:
- `attachment`: id; ticket_id NOT NULL REFERENCES ticket ON DELETE CASCADE; comment_id NULL REFERENCES comment ON DELETE CASCADE; uploader_id NOT NULL REFERENCES users; original_name varchar(255) NOT NULL; content_type varchar(100) NOT NULL; size_bytes bigint NOT NULL CHECK (size_bytes > 0); storage_key uuid NOT NULL UNIQUE; sha256 char(64) NOT NULL; is_internal boolean NOT NULL DEFAULT false; created_at timestamptz NOT NULL. Индекс (ticket_id).

`V9__create_security_events.sql` [Док 159]:
- `security_event`: id; type varchar(40) NOT NULL (LOGIN_SUCCESS, LOGIN_FAILURE, LOGIN_LOCKED, ACCESS_DENIED, TOKEN_REJECTED, PASSWORD_CHANGED, PASSWORD_RESET, USER_CREATED, USER_UPDATED, SETTINGS_CHANGED); username varchar(100) NULL; user_id bigint NULL REFERENCES users ON DELETE SET NULL; ip varchar(45) NULL; method varchar(10) NULL; path varchar(255) NULL; details varchar(1000) NULL; created_at timestamptz NOT NULL. Индексы (created_at), (lower(username), created_at).

`V10__seed_reference_data.sql` [Решение, правится админом]:
- `app_setting`: `sla.warning_threshold_percent=80` [Док 188]; `sla.default_response_minutes=1440`, `sla.default_resolution_minutes=2400` (для заявок без категории; равны «Прочим обращениям» пилота); `sla.priority_factor.LOW|MEDIUM|HIGH|CRITICAL=1.0`; `ticket.auto_close_working_days=3` [Док 169]. `routing.max_assignments_per_executor` не сидируется: при отсутствии берется env `MAX_ASSIGNMENTS` (по умолчанию 10 [Решение]).
- `priority_matrix` (типовая ITIL-матрица): HIGH/HIGH->CRITICAL; HIGH/MEDIUM, MEDIUM/HIGH->HIGH; HIGH/LOW, MEDIUM/MEDIUM, LOW/HIGH->MEDIUM; MEDIUM/LOW, LOW/MEDIUM, LOW/LOW->LOW (первое - impact, второе - urgency).
- `work_schedule`: пн-пт 09:00-18:00, перерыв 13:00-14:00 (8 ч - как в расчетах ВКР [Док 352]); сб, вс - выходные.
- `notification_template`: 13 шаблонов раздела 11; коды, названия, темы и тексты по умолчанию - дословно из `../frontend/src/mocks/seed/templates.ts` (правила - contract-appendix.md, раздел Ж).

`V11__seed_categories.sql` [Док 316-317]: 5 корневых категорий пилота, SLA в рабочих минутах (1 рабочий день = 8 ч):
- «Программные сбои (AutoCAD, Autodesk Revit, ЛИРА-САПР, 1С)»: 120 / 480.
- «Рабочая станция и периферия»: 240 / 1440.
- «Сетевые инциденты и удаленный доступ»: 240 / 1440.
- «Управление доступом и учетными записями»: 480 / 1440 (3 раб. дня).
- «Прочие обращения»: 1440 / 2400 (5 раб. дней).
- Группы не сидируются (составы ИТ-отдела неизвестны).

`V12__email_outbox_template_code.sql` [Решение]: `email_outbox.template_code varchar(50) NULL` (код шаблона строки; нужен для объединения писем о смене статуса [P1]).

Демо-данные [P1]: `src/main/resources/db/demo/V1000__demo_data.sql` (по пользователю каждой роли, группы «Сеть», «Рабочие станции», «Лицензионное ПО» [Док 175], 30 заявок в разных статусах). Подключение: бин `FlywayConfigurationCustomizer` добавляет `classpath:db/demo` к locations только в профиле dev и при `app.demo-data=true` (`app.demo-data: ${APP_DEMO_DATA:false}`); [Решение] Ф9: в профилях default и test `APP_DEMO_DATA=true` игнорируется. Строки вставляются без явных id (PK `GENERATED ALWAYS`), ссылки - подзапросами по `lower(username)` и именам; [Решение] Ф9: все INSERT справочных строк (users, executor_group, category, user_group, category_group, ticket_number_counter) - `ON CONFLICT DO NOTHING` без цели (покрывает и конфликт по `lower(email)`), заявки, история и комментарии рассчитаны на свежую базу. [Решение] Ф9: пароль демо-учеток хранится в V1000 только как BCrypt-хеш (cost 10), один на все учетки; соответствие проверяет модульный тест. Поэтому `admin`, уже созданный `AdminBootstrapRunner` в существующей базе, сохраняет свой пароль, а миграция не падает на уникальном индексе. В продакшене выключено. Базу с примененными демо-данными нужно пересоздать перед применением любой позднейшей миграции схемы. Состав пользователей (логины, ФИО, роли, группы, активность, `must_change_password`, пароль `Demo2026`), групп и подкатегорий демо-данных совпадает с seed мок-бэкенда (`../frontend/src/mocks/seed/users.ts`, `catalog.ts`, `reference.ts` - источник истины для демо-учеток); заявки - произвольные 30.

Начальный администратор [Решение]: `AdminBootstrapRunner` при старте, если нет ни одного активного ADMIN, создает пользователя из `ADMIN_USERNAME`, `ADMIN_PASSWORD`, `ADMIN_EMAIL` с `must_change_password=true`. Переменные проверяются только в этом случае: пустые - старт с ошибкой и понятным сообщением; пользователь с `ADMIN_USERNAME` уже есть - старт с ошибкой «Пользователь <имя> существует, но не является активным администратором». Вход: без демо-данных - `ADMIN_USERNAME`/`ADMIN_PASSWORD`; в новой базе с демо-данными (Ф9+) Flyway раньше создает `admin`/`Demo2026`, и bootstrap не выполняется.

## 7. Роли и права

Роли фиксированы, enum [Док 195]. Проверка в два уровня: URL-правила в SecurityConfig (раздел 15) и объектные правила в `TicketAccessPolicy` (используется и в Specification, и в проверках действий, и для вычисления `allowedTransitions`/`permissions` в TicketDto).

Видимость заявок (на уровне SQL, Specification [Док 218]):
- REQUESTER: `requester_id = me`.
- EXECUTOR: `assignee_id = me OR assigned_group_id IN (мои группы) OR requester_id = me` [Решение по #6] [Решение: созданные собой].
- OPERATOR, ADMIN: все [Док 176, 218].
- ANALYST: нет доступа к `/api/tickets/**` (403) [Док 177].
- Чужая (невидимая) заявка: 403 `FORBIDDEN` [Решение]; несуществующая: 404.

| Действие | REQUESTER | OPERATOR | EXECUTOR | ANALYST | ADMIN | Источник |
|---|---|---|---|---|---|---|
| Создать заявку (заявитель = сам) | да | да | да | нет | да | [Док 173, прил.2]; для персонала [Решение] |
| Список/карточка | свои | все | свои/группы/созданные | нет | все | [Док 218] |
| Публичный комментарий | своя, не терминальная | да | видимые | нет | да | [Док 173-174, 168] |
| Внутренний комментарий / видеть внутренние | нет | да | да | нет | да | [Док 197, 253]; ADMIN [Решение] |
| Переходы статусов | см. раздел 8 | | | | | [Док 217] |
| Классификация (категория, приоритет, impact/urgency) | нет | да | нет | нет | да | [Док 174, 183] |
| Назначить исполнителя/группу | нет | да | себе или коллеге (EXECUTOR/OPERATOR) из видимой заявки | нет | да | [Док 174, 176, 183] |
| Эскалировать вручную | нет | нет | нет | нет | да | [Док 176]; механизм [Решение] |
| Матрица приоритетов (чтение, `GET /api/priority-matrix`) | нет | да | нет | нет | да | [Решение] |
| Оценить решение | своя, CLOSED, 1 раз | нет | нет | нет | нет | [Док 182, 252] |
| Вложения: загрузить | своя, не терминальная | да | видимые | нет | да | [Док 148] |
| Вложения: удалить | свое | свое | свое | нет | любое; в CLOSED/CANCELLED удаление запрещено всем (422 TICKET_CLOSED) [Решение] | [Решение] |
| Дашборд, отчеты, экспорт | нет | нет (403) | нет | да | да | [Док 177, 287]; ADMIN [Решение] |
| Админ-API `/api/admin/**` | 403 | 403 | 403 | 403 | да | [Док 192] |
| Справочники на чтение (категории) | да | да | да | нет | да | [Решение] |
| Группы и список пользователей для назначения | нет | да | да | нет | да | [Решение] |

Ограничения ADMIN: может перенаправлять, эскалировать и принудительно закрывать [Док 176], а также повышать приоритет и отменять [Решение]; смена статуса - только по матрице переходов (принудительное закрытие = RESOLVED -> CLOSED или отмена [Решение]). Назначить исполнителем ADMIN нельзя [Решение; Док 176: роль администратора ИС не должна автоматически совмещаться с ролью системного администратора предприятия, являющегося исполнителем]. Нельзя деактивировать себя, понизить свою роль или оставить систему без активного ADMIN -> 409 `LAST_ADMIN`.

## 8. Жизненный цикл: статусная машина

Матрица переходов (8 переходов) [Док 217]; терминальные CLOSED, CANCELLED; все прочие (в т.ч. NEW -> CLOSED [Док 123]) -> 422 `INVALID_STATUS_TRANSITION` (`InvalidStatusTransitionException` [Док 218]).

| # | Переход | Кто | Обязательные данные | Побочные эффекты |
|---|---|---|---|---|
| 1 | NEW -> IN_PROGRESS | OPERATOR, ADMIN; EXECUTOR (видимая заявка) | - | если `assignee_id IS NULL` и актор OPERATOR/EXECUTOR - назначить актора (группа сохраняется) |
| 2 | NEW -> CANCELLED | OPERATOR, ADMIN (причина обязательна); REQUESTER - своя (причина необязательна) | comment | - |
| 3 | IN_PROGRESS -> AWAITING_REQUESTER | OPERATOR, ADMIN, EXECUTOR | comment (вопрос заявителю, создается публичный комментарий) | уведомление заявителю [Док 167] |
| 4 | IN_PROGRESS -> RESOLVED | OPERATOR, ADMIN, EXECUTOR | resolution (1-4000) | `resolved_at=now`, `ticket.resolution`, `auto_close_at` (раздел 10); если `resolved_at > resolution_due_at` - `resolution_breached_at = resolution_due_at` |
| 5 | IN_PROGRESS -> CANCELLED | OPERATOR, ADMIN | comment (причина) | - |
| 6 | AWAITING_REQUESTER -> IN_PROGRESS | OPERATOR, ADMIN, EXECUTOR; автоматически при публичном комментарии владельца-заявителя (changed_by = заявитель) | - | уведомление исполнителю или операторам [Док 167] |
| 7 | RESOLVED -> CLOSED | REQUESTER (своя, «Подтвердить»); OPERATOR, ADMIN; Система (автозакрытие) | - | `closed_at=now`, `auto_close_at=NULL` |
| 8 | RESOLVED -> IN_PROGRESS | REQUESTER (своя), OPERATOR, ADMIN | comment (что не устранено) [Док 169] | `resolved_at=NULL`, `auto_close_at=NULL`, `resolution` сохраняется до перезаписи; сроки SLA и уже установленные отметки нарушения не сбрасываются (правило повторного открытия, раздел 10); уведомление исполнителю и операторам [Док 169] |

Заявитель-владелец в правилах переходов (#2, #7, #8) и автоперехода #6 = пользователь с ролью REQUESTER, `requester_id = me`; персонал-автор действует по своей роли.

Каждый успешный переход в одной транзакции [Док 218]: запись `ticket_status_history` (с comment_id, если был комментарий), `updated_at=now`, проверка `version` (если передана), фиксация первой реакции (ниже), публикация `TicketStatusChangedEvent`.

Первая реакция (`first_response_at`) [Док 188: «первое действие оператора или исполнителя»; Решение]: момент первого из действий пользователя с ролью OPERATOR, EXECUTOR или ADMIN: переход статуса, комментарий (любой), ручное назначение, изменение классификации. Автоназначение и ручная эскалация (в том числе создаваемый ею внутренний комментарий) не считаются. Если `first_response_at > response_due_at` - `response_breached_at = response_due_at`.

Закрытие по истечении срока ожидания ответа [Док 183; Решение]: новых переходов нет. Клиент последовательно выполняет #6 (AWAITING_REQUESTER -> IN_PROGRESS), #4 (-> RESOLVED, обязательный `resolution`) и #7 (-> CLOSED) от имени OPERATOR или ADMIN; все побочные эффекты и уведомления этих переходов действуют как обычно. При ошибке шага заявка остается в достигнутом статусе.

Ручная эскалация [Док 176; Решение] - не переход статуса. `POST /api/tickets/{id}/escalate`, только ADMIN, обязательная причина; для CLOSED и CANCELLED - 422 `TICKET_CLOSED`. В одной транзакции: внутренний комментарий с причиной (без `CommentAddedEvent`; первой реакцией не считается), событие `ESCALATED`, `updated_at=now`, проверка `version`, публикация `TicketEscalatedEvent`. Исполнитель, приоритет и сроки SLA не меняются (для этого - назначение и классификация).

Реализация: `TicketStatusMachine` - статическая `EnumMap<TicketStatus, Set<TicketStatus>>` (переходы) + метод `allowedTransitions(ticket, user)` с ролевыми правилами таблицы. Таблица ролей покрывается параметризованным тестом по всем 6x6 парам x 5 ролей.

## 9. Маршрутизация

Интерфейс `RoutingStrategy { Optional<RoutingResult> findAssignee(Ticket ticket); }` (`RoutingResult(User assignee, ExecutorGroup group)`), реализация `LoadBalancedRoutingStrategy` [Док 213, 219]. `RoutingService.route(ticket)` вызывается из `TicketService.createTicket` в той же транзакции, после INSERT заявки [Док 216], и при смене категории у заявки в статусе NEW без исполнителя [Решение].

Алгоритм [Док 219-221]:
1. Если `category_id IS NULL` -> пусто (результат ROUTING_FAILED, причина «нет категории»).
2. Группы: `category_group` для категории; если у подкатегории групп нет - группы родителя [Решение].
3. Кандидаты: активные пользователи с ролью EXECUTOR из этих групп; строки блокируются до конца транзакции.
4. Нагрузка: число заявок со статусом NEW или IN_PROGRESS на каждого кандидата - одним запросом с агрегацией.
5. Отбор: нагрузка `< max_assignments_per_executor` (настройка, по умолчанию из `MAX_ASSIGNMENTS`); минимум нагрузки; при равенстве - `last_assigned_at` раньше (NULL - первым); затем меньший id.
6. Если кандидатов нет - пусто. Иначе: `assignee_id`, `assigned_group_id` = группа кандидата из шага 2 (при нескольких - с меньшим id), `users.last_assigned_at=now`, событие `AUTO_ASSIGNED`.
7. Пусто: заявка остается без исполнителя, `ROUTING_FAILED`, уведомление операторам [Док 187, 221].

SQL (точно):
```sql
-- шаг 3: кандидаты с блокировкой (FOR UPDATE, без SKIP LOCKED; порядок по id против дедлоков)
SELECT u.id
FROM users u
WHERE u.role = 'EXECUTOR' AND u.is_active
  AND EXISTS (SELECT 1 FROM user_group ug
              WHERE ug.user_id = u.id AND ug.group_id IN (:groupIds))
ORDER BY u.id
FOR UPDATE OF u;

-- шаг 4: нагрузка (выполняется после получения блокировок; READ COMMITTED видит заявки, закоммиченные конкурентами)
SELECT t.assignee_id, count(*) AS load
FROM ticket t
WHERE t.assignee_id IN (:candidateIds) AND t.status IN ('NEW','IN_PROGRESS')
GROUP BY t.assignee_id;
```
[Решение] Ф4: фактический режим блокировки и SQL - раздел 21, Ф4.

Параметры - коллекции (`List<Long>`), Spring/Hibernate раскрывают их в список `?`; запись `= ANY(:list)` с коллекцией дает синтаксическую ошибку.
Ручное назначение (PATCH assignee) также обновляет `last_assigned_at` назначенного.

## 10. SLA и рабочий календарь

Нормативы [Решение по #1]:
- База: `category.sla_*_minutes`; у подкатегории NULL - от родителя; заявка без категории - `sla.default_*_minutes`.
- Эффективное значение = `max(1, round(база x sla.priority_factor.<priority>))` минут рабочего времени.
- `response_due_at = addWorkingMinutes(created_at, eff_response)`; `response_warning_at = addWorkingMinutes(created_at, ceil(eff_response x threshold / 100))`; аналогично для решения. Отсчет от `created_at` (дефект ВКР №2 - отсчет от updated_at [Док 301]).
- Пересчет: при создании и при изменении категории/приоритета (от исходного `created_at`); метки `*_warned_at`/`*_breached_at` сбрасываются, если новая метка позже текущего момента и цель еще не достигнута. Изменения настроек и календаря действуют для новых расчетов немедленно, без перезапуска [Док 155]; уже рассчитанные сроки не пересчитываются [Решение].
- Пауза в «Ожидании» не применяется (документ считает от создания до решения) [Решение]; пауза - [P2] настройкой.
- Решение для SLA = достижение RESOLVED (`resolved_at`), как в отчетном SQL ВКР [Док 228].
- Правило повторного открытия (переход #8) [Решение]: `resolution_due_at` не меняется; `resolved_at` очищается, и заявка снова активна по цели RESOLUTION; уже установленный `resolution_breached_at` не снимается; при повторном решении нарушение проверяется заново по новому `resolved_at` относительно того же `resolution_due_at` (первое решение в срок не защищает от нарушения при повторном).

Календарь: `CalendarService.intervalsFor(LocalDate)` -> отсортированный список рабочих интервалов `[from, to)` (исключение на дату важнее недельного графика; перерыв делит день на 2 интервала). Кэш в памяти, сбрасывается при изменении графика/исключений. Валидация: в графике должен быть хотя бы один рабочий день (иначе 422 `SCHEDULE_NO_WORKING_DAYS`).

`WorkingTimeCalculator.addWorkingMinutes(Instant start, long minutes)` (minutes > 0), пояс `APP_TIMEZONE`, точность до секунды:
```java
ZonedDateTime t = start.atZone(zone);
long remaining = minutes * 60;                                // секунды
for (int day = 0; day < 3660; day++) {
    LocalDate d = t.toLocalDate();
    for (Interval iv : calendar.intervalsFor(d)) {            // отсортированы
        ZonedDateTime from = d.atTime(iv.from()).atZone(zone);
        ZonedDateTime to   = d.atTime(iv.to()).atZone(zone);
        if (!t.isBefore(to)) continue;
        ZonedDateTime s = t.isAfter(from) ? t : from;
        long avail = Duration.between(s, to).getSeconds();
        if (remaining <= avail) return s.plusSeconds(remaining).toInstant();
        remaining -= avail;
    }
    t = d.plusDays(1).atStartOfDay(zone);
}
throw new IllegalStateException("Рабочий календарь не содержит рабочего времени");
```
Автозакрытие [Док 169]: `auto_close_at` = «то же время через N рабочих дней»: (1) t = начало ближайшего рабочего интервала, если `resolved_at` вне рабочего времени, иначе `resolved_at`; (2) N раз перейти к следующей дате, у которой есть рабочие интервалы; (3) результат = эта дата + локальное время t, ограниченное границами рабочего дня этой даты.

`SlaMonitoringService` [Док 188, 213]: `@Scheduled(fixedDelayString = "${app.sla.check-interval:60s}")`. За прогон (батч до 500, `FOR UPDATE SKIP LOCKED`, отдельная транзакция):
- активные (NEW, IN_PROGRESS, AWAITING_REQUESTER), `first_response_at IS NULL`, `response_warning_at <= now`, `response_warned_at IS NULL` -> `response_warned_at=now`, событие SLA_WARNING;
- то же для решения (`resolved_at IS NULL`, `resolution_warning_at <= now`, `resolution_warned_at IS NULL`);
- `response_due_at <= now`, ответа нет, `response_breached_at IS NULL` -> `response_breached_at = response_due_at` (точное время нарушения [Док 152, 170]), событие SLA_BREACHED; аналогично для решения;
- собранные за прогон события -> одна сводка каждому оператору [Док 191].
`AutoCloseJob`: каждые 5 минут, `status='RESOLVED' AND auto_close_at <= now` -> переход 7 от имени Системы.

Состояние SLA для DTO (`SlaState`), вычисляется сервером на текущий момент:
- CANCELLED -> `NOT_APPLICABLE`;
- есть `response_breached_at` или `resolution_breached_at` -> `BREACHED`;
- RESOLVED или CLOSED без нарушений -> `MET`;
- активная: (ответа нет и now >= response_due_at) или now >= resolution_due_at -> `BREACHED`; (ответа нет и now >= response_warning_at) или now >= resolution_warning_at -> `WARNING`; иначе `OK`.
- `activeTarget` = RESPONSE, если ответа нет, иначе RESOLUTION (для активных), `activeDueAt` - соответствующий срок; для остальных - null.
Фильтр списка `sla=OK|WARNING|BREACHED` реализуется в Specification теми же условиями по сохраненным колонкам.

- [Решение] Срок, выходящий за горизонт рабочего календаря в 3660 дней, ограничивается концом горизонта (00:00 `APP_TIMEZONE` даты «начало + 3660 дней»). Исключение остается только для календаря без рабочего времени в пределах горизонта.

## 11. Уведомления

Механизм [Док 191, 212-213; Решение]: `TicketService`/`SlaMonitoringService` публикуют события (`TicketCreatedEvent`, `TicketStatusChangedEvent` [Док 216, 218], `TicketAssignedEvent`, `CommentAddedEvent`, `TicketEscalatedEvent`, `SlaWarningEvent`, `SlaBreachedEvent`, `SlaDigestEvent`) с идентификаторами и `actorId`. `NotificationService` - `@TransactionalEventListener(phase = AFTER_COMMIT)` + `@Async("notificationExecutor")` + `@Transactional(REQUIRES_NEW)`: загружает данные, рендерит шаблон, пишет строки `email_outbox` и `notification` (in-app). Ошибки логируются и не влияют на основную транзакцию [Док 191]. Инициатору события уведомление не отправляется. Исключение: TICKET_CREATED_REQUESTER отправляется заявителю и тогда, когда он сам создал заявку [Док 149]. Получатели, каналы и форматы переменных уточнены в contract-appendix.md, раздел Ж (приоритет над таблицей ниже).

`EmailOutboxSender`: `@Scheduled` каждые 15 с, выбирает до 50 PENDING с `next_attempt_at <= now` (`FOR UPDATE SKIP LOCKED`), отправляет через JavaMailSender (text/plain, UTF-8, From = `MAIL_FROM`). Успех -> SENT. Ошибка -> attempts+1, `next_attempt_at = now + min(2^attempts, 60) мин`, `last_error`; после 10 попыток - FAILED (видно в журнале админа). Так письма не теряются при недоступности SMTP [Док 158]. `MAIL_ENABLED=false` -> письма остаются в outbox со статусом PENDING и не отправляются (разработка без SMTP).

[P1] Объединение писем заявителю: строка outbox для TICKET_STATUS_CHANGED_REQUESTER создается с `next_attempt_at = now + 60 s`; при постановке более нового письма о статусе той же заявки тому же получателю (STATUS_CHANGED/RESOLVED/CLOSED) старые PENDING-строки TICKET_STATUS_CHANGED_REQUESTER удаляются. Так составные действия дают одно письмо. In-app не объединяется.

Шаблоны: подстановка `{{переменная}}`; значения экранируются для текста; неизвестная переменная при сохранении -> 422 `UNKNOWN_TEMPLATE_VARIABLE`. Переменные документа [Док 153]: `ticketNumber`, `requesterName`, `createdAt`, `category`, `resolution`. Дополнительно [Решение]: `title`, `status`, `priority`, `assigneeName`, `groupName`, `responseDueAt`, `resolutionDueAt`, `comment`, `ticketUrl` (`APP_BASE_URL` + `/tickets/{id}`), `routingResult`, `ticketsList` (для сводки), `recipientName`. Отключенный шаблон (`is_enabled=false`) - уведомление не создается.

| Код шаблона | Событие | Получатели | Каналы | Источник |
|---|---|---|---|---|
| TICKET_CREATED_REQUESTER | создание | заявитель (номер, нормативное время реакции) | e-mail | [Док 149, 166, 191] |
| TICKET_CREATED_OPERATOR | создание (+ результат маршрутизации) | все активные OPERATOR | e-mail, in-app | [Док 153, 187, 221] |
| TICKET_ASSIGNED_EXECUTOR | назначение исполнителя или группы | исполнитель; при назначении только группы - активные EXECUTOR назначенной группы | e-mail, in-app | [Док 153, 168] |
| TICKET_STATUS_CHANGED_REQUESTER | смена статуса (кроме RESOLVED, CLOSED) | заявитель | e-mail, in-app | [Док 153] |
| TICKET_RESOLVED_REQUESTER | -> RESOLVED (решение, просьба подтвердить) | заявитель | e-mail, in-app | [Док 169] |
| TICKET_CLOSED_REQUESTER | -> CLOSED (с решением) | заявитель | e-mail, in-app | [Док 153, 191] |
| TICKET_COMMENT_REQUESTER | публичный комментарий другого автора | заявитель | e-mail, in-app | [Док 153] |
| TICKET_COMMENT_STAFF | публичный комментарий заявителя заявки (`authorId = requester_id`, при любой роли) | исполнитель; если нет - операторы | e-mail, in-app | [Решение] |
| TICKET_REOPENED_STAFF | RESOLVED -> IN_PROGRESS | исполнитель и операторы | e-mail, in-app | [Док 169] |
| TICKET_ESCALATED | ручная эскалация | исполнитель (без исполнителя - активные EXECUTOR назначенной группы) и все активные OPERATOR; из этого списка остаются только пользователи с ролью OPERATOR, EXECUTOR или ADMIN (REQUESTER и ANALYST исключаются; все ADMIN отдельно не добавляются) | e-mail, in-app | [Док 176; Решение] |
| SLA_WARNING | достигнут порог | исполнитель (e-mail, in-app), ADMIN (in-app); без исполнителя - операторы | см. слева | [Док 152, 153, 170] |
| SLA_BREACHED | нарушение | исполнитель + все активные ADMIN (эскалация) | e-mail, in-app | [Док 170] |
| SLA_DIGEST_OPERATOR | итог прогона с предупреждениями/нарушениями | все активные OPERATOR | e-mail, in-app | [Док 191] |

In-app API - раздел 14.9 [P1].

- [Решение] При переполнении очереди уведомлений задача отбрасывается с записью ERROR в лог, а не бросает исключение после коммита. Потеря уведомлений при падении JVM - принятый риск; создание строк outbox в основной транзакции - P2.

## 12. Вложения

[Док 148; параметры - Решение]
- Хранение: файловая система, `ATTACHMENTS_DIR` (по умолчанию `./data/attachments` относительно рабочего каталога; на этапе Ф11 - `/data/attachments` на именованном томе `attachments-data`); путь `yyyy/MM/<uuid>`; имя от пользователя хранится только в БД. В БД - метаданные и SHA-256.
- Лимиты: `ATTACHMENT_MAX_SIZE_MB=10` на файл, до 5 файлов за запрос. `application.yml`: `spring.servlet.multipart.max-file-size: ${ATTACHMENT_MAX_SIZE_MB:10}MB`, `spring.servlet.multipart.max-request-size: 55MB` (умолчания Spring Boot 1MB/10MB отклонили бы файлы больше 1 МБ). `MaxUploadSizeExceededException` -> 413 `ATTACHMENT_TOO_LARGE` (на Jetty при превышении лимита multipart ожидается именно это исключение: Spring issue #31850, распознавание по тексту сообщения; интеграционный тест на 413 обязателен). Nginx `client_max_body_size 55m` (Ф11). 0 или больше 5 частей `files` -> 400 `VALIDATION_FAILED` (`files`, «Прикрепите от 1 до 5 файлов»); `commentId` не из этой заявки или невидим -> 400 `VALIDATION_FAILED` (`commentId`, «Комментарий не найден»). Порядок проверок - как в `../frontend/src/mocks/handlers/attachments.ts`: количество, видимость (403/404), терминальный статус (422), право (403), размер (413), расширение (415), commentId (400).
- Разрешенные расширения (настройка `ATTACHMENT_ALLOWED_EXTENSIONS`): png, jpg, jpeg, gif, webp, pdf, txt, log, csv, zip, 7z, docx, xlsx, dwg. Иначе 415 `ATTACHMENT_TYPE_NOT_ALLOWED`; размер - 413 `ATTACHMENT_TOO_LARGE`.
- Видимость: вложения внутреннего комментария - `is_internal=true`, видны как внутренние комментарии. Внутреннее вложение для REQUESTER - 404 `NOT_FOUND` (скачивание и удаление).
- Скачивание: `Content-Disposition: attachment; filename*=UTF-8''...`, `X-Content-Type-Options: nosniff`, `Content-Type` из БД. Параметр `inline=true` разрешен только для png/jpeg/gif/webp при совпадении сигнатуры файла (magic bytes), иначе всегда attachment.
- Запись: сначала файл во временный файл, затем строка БД, затем перемещение; при ошибке транзакции файл удаляется. Удаление: строка БД + файл после коммита.
- [Решение] Хранимый `content_type` определяется сервером по расширению; заявленный клиентом Content-Type игнорируется (защита от подмены типа). Неизвестное расширение, разрешенное настройкой, -> `application/octet-stream`.
- [Решение] 413 дает только лимит multipart сервлета, в сервисе размер не проверяется. Jetty разбирает тело до контроллера, поэтому 413 предшествует всем остальным проверкам (количество, 403, 404, 422), в отличие от порядка мока.
- [Решение] Файл в 0 байт -> 400 `VALIDATION_FAILED` (`files`, «Файл пустой»); проверяется после расширения и до `commentId` (в V8 `CHECK (size_bytes > 0)`).
- [Решение] Запрос не `multipart/form-data` и прочие ошибки разбора multipart (не по размеру) -> 400 `MALFORMED_REQUEST`; `consumes` не задается, чтобы не получить 415, пересекающийся с `ATTACHMENT_TYPE_NOT_ALLOWED`.
- [Решение] Загрузка не изменяет строку `ticket` (`updatedAt`, `version`, первая реакция) и не берет блокировок: клиент загружает файлы сразу после комментария и затем присылает `version`. Гонка с одновременным закрытием заявки допустима.
- [Решение] Путь `<dir>/<yyyy>/<MM>/<uuid>`: год и месяц берутся из `created_at` в UTC; `created_at` усекается до микросекунд, чтобы путь восстанавливался по значению из БД.
- [Решение] Перемещение выполняется внутри транзакции; при откате удаляются временные и конечные файлы. При неизвестном исходе транзакции (`STATUS_UNKNOWN`) файлы не удаляются, пишется предупреждение. Файл-сирота после падения JVM между перемещением и коммитом допустим (очистка - P2).
- [Решение] Имя файла очищается: отбрасывается путь (до последнего `/` или `\`), управляющие символы и символы Unicode категории FORMAT удаляются, пробелы по краям обрезаются, длина ограничена 255 символами с сохранением расширения.
- [Решение] Строка в БД есть, а файла нет -> 404 «Вложение не найдено.» и предупреждение в лог.
- [Решение] `commentId` при загрузке должен быть комментарием, написанным загружающим; иначе 400 `commentId` «Комментарий не найден».

## 13. Аналитика и экспорт

`ReportService` [Док 224-230]: только чтение, `@Transactional(readOnly = true, isolation = REPEATABLE_READ)`; кэш Caffeine TTL 1 ч для периодов длиннее 31 дня [Док 230], ключ (start, end, granularity).

Определения [Решение, совместимо с Док 225-229]:
- Период `[start, end]` - даты в `APP_TIMEZONE`, полуинтервал `[start 00:00, end+1 00:00)`. Когорта - заявки, созданные в периоде (как в SQL ВКР).
- `total` - число заявок когорты; `byStatus` - по статусам (`COUNT(*) FILTER (WHERE status = ...)` [Док 225]); `closed` - CLOSED.
- `avgResolutionMinutes` - AVG(resolved_at - created_at) по CLOSED когорты [Док 226]; null, если таких нет.
- `avgFirstResponseMinutes` - AVG(first_response_at - created_at) по заявкам с ответом [Док 189].
- SLA: `evaluated` = CLOSED когорты; `breached` = из них с `resolution_breached_at IS NOT NULL`; `met = evaluated - breached`; `compliancePercent = met * 100 / evaluated` (1 знак), null при evaluated = 0 [Док 228; Решение]. `responseBreached` - число заявок когорты с нарушением реакции.
- `byCategory` - по корневой категории (подкатегории сворачиваются в корень), включая «Без категории» (`categoryId = null`): total, closed, avgResolutionMinutes, slaBreaches, avgFirstResponseMinutes [Док 189]; сортировка по total убыв. [Док 227, рис.4].
- `byPriority` - аналогично по приоритету [Док 154]; `byAssignee` - по текущему исполнителю: assigned, closed, avgResolutionMinutes, slaBreaches [Док 154].
- `timeline` - ряд с нулями (`generate_series`), шаг DAY/WEEK (с понедельника)/MONTH: `created` по created_at [Док 229], `closed` по closed_at [P1]. По умолчанию granularity = DAY при периоде <= 62 дней, иначе WEEK.
- `rating`: avgRating, ratedCount [P1].
- Ограничения: start <= end, период <= 731 дня -> иначе 400 `VALIDATION_FAILED`.
- Сравнение периодов [Док 184; форма - Решение]: `getComparison(start, end, compareStart, compareEnd, granularity)` возвращает две сводки `ReportSummaryDto`, рассчитанные по тем же определениям в одной транзакции REPEATABLE READ; ограничения периода действуют для каждого из двух; разности считает клиент.
- `byStatus` - источник диаграммы структуры по статусам [Док 189-190].
- Уточнения (счет нарушений в разбивках, округление, пустые группы, сортировка, поля ошибок 400, имя файла экспорта) - contract-appendix.md, раздел Д.

Экспорт [Док 239-240]: `GET /api/reports/export?start&end&granularity?` (правило `granularity` по умолчанию - как в summary) -> xlsx, имя `report_YYYYMMDD_YYYYMMDD.xlsx`. Листы: «Сводка» (Показатель, Значение), «По категориям» (Категория, Всего заявок, Среднее время закрытия (мин.), Нарушений SLA), «Динамика» (Дата, Количество) [Док 240]; [P1] «По приоритетам», «По исполнителям». Заголовки - жирный шрифт и заливка, ширина колонок по содержимому, числа - числовые ячейки.

## 14. REST API

### 14.1 Соглашения
- База `/api`, JSON, camelCase. Моменты времени - ISO 8601 UTC без долей секунды (`2026-06-09T20:48:00Z`, как `../frontend/src/mocks/time.ts`): сериализатор `Instant` в Jackson усекает до секунд; даты - `YYYY-MM-DD`; время графика - `HH:mm` (`@JsonFormat(pattern = "HH:mm")` на полях `LocalTime`). Параметры-даты (`createdFrom`, `createdTo`, `from`, `to`) - даты в `APP_TIMEZONE`, включительно. Jackson 3: пакеты `tools.jackson.*` (аннотации остаются в `com.fasterxml.jackson.annotation`), собственные сериализаторы используют типы `tools.jackson`; даты по умолчанию пишутся строками ISO-8601.
- Все, кроме `POST /api/auth/login`, требуют `Authorization: Bearer <token>` [Док 208].
- Пагинация [Решение]: `page` (с 0), `size` (по умолчанию 20, максимум 100); ответ `PageResponse<T> { content: T[], page: number, size: number, totalElements: number, totalPages: number }`. `size` вне 1-100 -> 400 `VALIDATION_FAILED` (`size`, «От 1 до 100»); `page` не целое >= 0 -> 400 `MALFORMED_REQUEST`. `unassigned`, `mine`, `unreadOnly` принимают только `true`/`false` (параметр - строка с проверкой), иначе 400 `MALFORMED_REQUEST`.
- Сортировка [Док 302]: `sortBy` из белого списка, `sortDir=asc|desc`; иное - 400 `INVALID_SORT_FIELD`.
- Оптимистическая блокировка [P1]: мутирующие запросы к заявке принимают необязательное `version`; несовпадение - 409 `VERSION_CONFLICT`.
- Ошибки - раздел 16. Колонка «Ист.»: Д - эндпоинт есть в документе [Док 208, прил.1]; Н - новый (закрывает пробел или улучшение).
- Уточнения контракта, выявленные при разработке клиента на моке, - `docs/contract-appendix.md`; формы DTO клиента - `../frontend/src/app/core/api/models.ts` и `admin-models.ts`; перечень эндпоинтов мока - `../frontend/src/mocks/endpoints.ts` (каждый должен быть реализован).
- [Решение] `page*size > 2147483647` -> 400 `MALFORMED_REQUEST` (`page`).

### 14.2 Перечисления (общие с frontend)
`UserRole`, `TicketStatus`, `TicketPriority` (как в V1); `ImpactLevel` = LOW | MEDIUM | HIGH; `SlaState` = OK | WARNING | BREACHED | MET | NOT_APPLICABLE; `SlaTarget` = RESPONSE | RESOLUTION; `ReportGranularity` = DAY | WEEK | MONTH; `TicketEventType` (V5); `NotificationType` = коды шаблонов раздела 11; `SecurityEventType` (V9).

### 14.3 DTO
- `UserShortDto { id, fullName, role }`
- `UserDto { id, username, fullName, email, role, active, mustChangePassword, createdAt, lastLoginAt, groups: GroupRefDto[] }`; `GroupRefDto { id, name }`
- `UserLookupDto { id, fullName, role, groupIds: number[] }`
- `LoginRequest { username, password }`; `LoginResponse { accessToken, tokenType: "Bearer", expiresAt, user: UserDto }`
- `ChangePasswordRequest { currentPassword, newPassword }`
- `CategoryRefDto { id, name, parentId, parentName }`
- `CategoryDto { id, name, parentId, active, slaResponseMinutes, slaResolutionMinutes, effectiveSlaResponseMinutes, effectiveSlaResolutionMinutes, defaultPriority, groupIds: number[], children: CategoryDto[] }`
- `GroupDto { id, name, members: UserShortDto[], categoryIds: number[] }`
- `SlaInfoDto { state: SlaState, activeTarget: SlaTarget|null, activeDueAt, responseDueAt, resolutionDueAt, firstResponseAt, responseBreachedAt, resolutionBreachedAt }`
- `SlaBriefDto { state, activeTarget, activeDueAt }`
- `TicketSummaryDto { id, number, title, status, priority, category: CategoryRefDto|null, requester: UserShortDto, assignee: UserShortDto|null, group: GroupRefDto|null, createdAt, updatedAt, sla: SlaBriefDto }`
- `TicketPermissionsDto { canComment, canCommentInternal, canAssign, canClassify, canRate, canAttach, canEscalate }`
- `RatingDto { score, comment, ratedAt }`
- `TicketDto { id, number, title, description, status, priority, impact, urgency, category: CategoryRefDto|null, requester: UserShortDto, assignee: UserShortDto|null, group: GroupRefDto|null, resolution, createdAt, updatedAt, resolvedAt, closedAt, autoCloseAt, sla: SlaInfoDto, rating: RatingDto|null, allowedTransitions: TicketStatus[], permissions: TicketPermissionsDto, version }`
- `TicketCreateRequest { title (3-255 после trim), description (1-2000, не пустое после trim), categoryId?: number, priority?: TicketPriority }` [Док 185, 250-251]
- `ChangeStatusRequest { status, comment?: string (1-4000), resolution?: string (1-4000), version?: number }`
- `AssignRequest { assigneeId: number|null, groupId: number|null, version?: number }` - оба поля передаются всегда (клиент отправляет итоговое состояние)
- `ClassificationRequest { categoryId: number|null, priority?: TicketPriority, impact?: ImpactLevel, urgency?: ImpactLevel, version?: number }` - либо impact+urgency (приоритет вычисляется по матрице), либо priority; оба варианта сразу - 400
- `EscalateRequest { comment (1-4000), version?: number }`
- `CommentCreateRequest { body (1-4000), internal: boolean }`
- `CommentDto { id, ticketId, author: UserShortDto, body, internal, createdAt, attachments: AttachmentDto[] }`
- `StatusHistoryDto { id, fromStatus, toStatus, changedBy: UserShortDto|null, changedAt, comment: string|null, commentId: number|null }`
- `TicketEventDto { id, type: TicketEventType, actor: UserShortDto|null, oldValue, newValue, createdAt }`
- `RatingRequest { score (1-5), comment?: string (<=1000) }`
- `AttachmentDto { id, ticketId, commentId, fileName, contentType, sizeBytes, internal, uploadedBy: UserShortDto, createdAt, canDelete }` (`canDelete` вычисляет `TicketAccessPolicy`)
- `TicketCountersDto { unassigned, myActive, awaitingRequester, resolvedAwaitingConfirmation, slaWarning, slaBreached }` (в пределах видимости пользователя; `myActive` = `mine=true` и статус NEW/IN_PROGRESS/AWAITING_REQUESTER; `unassigned` = `assignee_id IS NULL` и статус NEW)
- `NotificationDto { id, type, title, body, ticketId, ticketNumber, createdAt, readAt }`; `UnreadCountDto { count }`
- `ReportSummaryDto { period: { start, end, granularity }, total, byStatus: Record<TicketStatus, number>, closed, avgResolutionMinutes, avgFirstResponseMinutes, sla: { evaluated, met, breached, compliancePercent, responseBreached }, rating: { avgRating, ratedCount }, byCategory: [{ categoryId, categoryName, total, closed, avgResolutionMinutes, slaBreaches, avgFirstResponseMinutes }], byPriority: [{ priority, total, closed, avgResolutionMinutes, slaBreaches }], byAssignee: [{ userId, fullName, assigned, closed, avgResolutionMinutes, slaBreaches }], timeline: [{ bucketStart, created, closed }] }`
- `ReportComparisonDto { current: ReportSummaryDto, comparison: ReportSummaryDto }`
- Админ: `UserCreateRequest { username, fullName, email, role, password?: string, groupIds: number[] }` (без password - генерируется временный; в обоих случаях `must_change_password=true`); `UserUpdateRequest { fullName, email, role, active, groupIds }`; `UserCreatedResponse { user: UserDto, temporaryPassword: string|null }`; `PasswordResetResponse { temporaryPassword }`; `CategoryUpsertRequest { name, parentId, slaResponseMinutes, slaResolutionMinutes, defaultPriority, active }`; `GroupUpsertRequest { name, memberIds, categoryIds }` (участники - только EXECUTOR [Док 219]; иначе, в том числе при непустых `groupIds` у пользователя с другой ролью, - 422 `MEMBER_NOT_EXECUTOR` [Решение]); `SettingsDto { slaWarningThresholdPercent (50-95), slaDefaultResponseMinutes, slaDefaultResolutionMinutes, priorityFactors: Record<TicketPriority, number> (0.1-10, шаг 0.1, ровно 4 ключа; ошибка - поле `priorityFactors.<KEY>`), autoCloseWorkingDays (1-30), maxAssignmentsPerExecutor (1-1000), timezone (только чтение) }`; `PriorityMatrixDto { entries: [{ impact, urgency, priority }] }` (ровно 9); `WorkScheduleDto { days: [{ dayOfWeek, working, startTime, endTime, breakStart, breakEnd }] }` (ровно 7); `CalendarExceptionDto { date, working, startTime, endTime, breakStart, breakEnd, description }`; `NotificationTemplateDto { code, name, subject, body, enabled, variables: string[], updatedAt }`; `TemplateUpdateRequest { subject, body, enabled }`; `TemplatePreviewResponse { subject, body }`; `SecurityEventDto { id, type, username, ip, method, path, details, createdAt }`; `EmailOutboxDto { id, recipientEmail, subject, status, attempts, lastError, createdAt, sentAt }`.

Валидация: username `^[A-Za-z0-9._-]{3,100}$`; email - формат, <= 255; fullName 1-255; пароль 8-72 символа и не больше 72 байт UTF-8 (ограничение BCrypt), минимум одна буква и одна цифра [Решение]; имена категорий/групп 1-100; SLA-минуты 1-525600, решение >= реакции.

- [Решение] Управляющие символы отклоняются: 400 `VALIDATION_FAILED`, «Недопустимые символы». В однострочных полях (тема заявки, fullName, названия категорий и групп) запрещены U+0000-U+001F, U+007F-U+009F и U+2028/U+2029; проверяется исходная строка, до trim. В многострочных полях (описание, комментарий, решение, причины отмены и возврата, комментарий оценки) из управляющих разрешены только `\n`, `\r`, `\t`. Темы писем и поля журнала (`username`, `details`, `path`) приводятся к одной строке (управляющие символы заменяются пробелами).

### 14.4 Аутентификация
| Метод и путь | Роли | Запрос -> ответ | Коды | Ист. |
|---|---|---|---|---|
| POST /api/auth/login | публичный | LoginRequest -> LoginResponse | 200; 400; 401 INVALID_CREDENTIALS (и для неактивных); 429 TOO_MANY_ATTEMPTS | Д |
| GET /api/auth/me | все | -> UserDto | 200; 401 | Н |
| POST /api/auth/change-password | все | ChangePasswordRequest -> LoginResponse (новый токен; `must_change_password=false`, `token_version+1` - прежние токены недействительны; событие PASSWORD_CHANGED) | 200; 400 VALIDATION_FAILED (`currentPassword`, `newPassword`); 422 INVALID_CURRENT_PASSWORD | Н |

Выход - на клиенте (удаление токена). Серверная инвалидация - через `token_version` (раздел 15).

### 14.5 Заявки
| Метод и путь | Роли | Запрос -> ответ | Коды | Ист. |
|---|---|---|---|---|
| GET /api/tickets | REQ, OPER, EXEC, ADMIN | query -> PageResponse<TicketSummaryDto> | 200; 400 | Д |
| POST /api/tickets | REQ, OPER, EXEC, ADMIN | TicketCreateRequest -> TicketDto, `Location` | 201; 400; 422 CATEGORY_INACTIVE | Д |
| GET /api/tickets/{id} | видимость | -> TicketDto | 200; 403; 404 | Д |
| PATCH /api/tickets/{id}/status | раздел 8 | ChangeStatusRequest -> TicketDto | 200; 400; 403; 409; 422 INVALID_STATUS_TRANSITION, RESOLUTION_REQUIRED, COMMENT_REQUIRED | Д |
| PATCH /api/tickets/{id}/assignee | OPER, ADMIN, EXEC | AssignRequest -> TicketDto | 200; 403; 409; 422 INVALID_ASSIGNEE (исполнитель неактивен, роль не EXECUTOR/OPERATOR, назначение ADMIN, или актор-EXECUTOR назначает не EXECUTOR/OPERATOR; соответствие исполнителя группе не проверяется [Решение]), TICKET_CLOSED | Д |
| PATCH /api/tickets/{id}/classification | OPER, ADMIN | ClassificationRequest -> TicketDto | 200; 400; 403; 409; 422 CATEGORY_INACTIVE, TICKET_CLOSED | Н [Док 174, 183] |
| POST /api/tickets/{id}/escalate | ADMIN | EscalateRequest -> TicketDto | 200; 400; 403; 409; 422 TICKET_CLOSED | Н [Док 176; Решение] |
| GET /api/tickets/{id}/comments | видимость | -> CommentDto[] (по возрастанию времени; внутренние скрыты от REQUESTER) | 200; 403 | Н [Док 253] |
| POST /api/tickets/{id}/comments | раздел 7 | CommentCreateRequest -> CommentDto | 201; 400; 403; 422 TICKET_CLOSED | Д |
| GET /api/tickets/{id}/history | видимость | -> StatusHistoryDto[] | 200; 403 | Н [Док 150, 186] |
| GET /api/tickets/{id}/events | видимость; REQUESTER - только ASSIGNEE_CHANGED, CATEGORY_CHANGED, PRIORITY_CHANGED | -> TicketEventDto[] | 200; 403 | Н [P1] |
| POST /api/tickets/{id}/rating | REQUESTER-владелец | RatingRequest -> TicketDto | 200; 400; 403; 409 ALREADY_RATED; 422 TICKET_NOT_CLOSED | Н [Док 182, 252] |
| GET /api/tickets/counters | REQ, OPER, EXEC, ADMIN | -> TicketCountersDto | 200 | Н [P1] |

Параметры `GET /api/tickets` [Док 208; дополнения - Решение/P1]: `status` (повторяемый), `priority` (повторяемый), `categoryId` (корень включает подкатегории), `assigneeId`, `unassigned=true`, `groupId`, `createdFrom`, `createdTo` (даты, включительно), `q` (полнотекстовый поиск `websearch_to_tsquery('russian', q)` по title/description/resolution; точное совпадение `number` или `id`), `mine=true` (`assignee = me OR requester = me`), `sla` (OK|WARNING|BREACHED), `page`, `size`, `sortBy` (id, createdAt, priority, status, updatedAt [Док 302], resolutionDueAt [P1]), `sortDir`. Сортировка по умолчанию: для OPERATOR/EXECUTOR/ADMIN - priority desc, createdAt asc (очередь [Док 167, 174]); для REQUESTER - createdAt desc.

Уточнения контракта [Решение]:
- Автоназначение актора при переходе #1 добавляет событие ASSIGNEE_CHANGED (actor = актор).
- Тело внутреннего комментария эскалации = текст причины.
- NEW -> CANCELLED заявителем с причиной создает публичный комментарий.
- Классификация без `priority` и без `impact`/`urgency` меняет только категорию.
- [Решение] Категорию можно выбрать, только если активны она и ее родитель; иначе 422 `CATEGORY_INACTIVE` (при создании и при смене категории в классификации).

### 14.6 Вложения
| Метод и путь | Роли | Запрос -> ответ | Коды | Ист. |
|---|---|---|---|---|
| POST /api/tickets/{id}/attachments | раздел 7 | multipart: часть `files`, повторяемая 1-5 раз (как отправляет клиент), `commentId?` -> AttachmentDto[] | 201; 400; 403; 404; 413; 415; 422 TICKET_CLOSED | Н [Док 148] |
| GET /api/tickets/{id}/attachments | видимость | -> AttachmentDto[] | 200; 403 | Н |
| GET /api/attachments/{id}/content | видимость заявки | `?inline=true` -> бинарный поток | 200; 403; 404 | Н |
| DELETE /api/attachments/{id} | раздел 7 | - | 204; 403; 404; 422 TICKET_CLOSED | Н |

### 14.7 Справочники и пользователи (не админ)
| Метод и путь | Роли | Ответ | Ист. |
|---|---|---|---|
| GET /api/categories | REQ, OPER, EXEC, ADMIN | CategoryDto[] (дерево, только активные) | Н (CategoryController [Док 202]) |
| GET /api/groups | OPER, EXEC, ADMIN | GroupDto[] | Н |
| GET /api/priority-matrix | OPER, ADMIN | PriorityMatrixDto (только чтение, для предпросмотра приоритета при классификации) | Н [Решение] |
| GET /api/users?role=(повторяемый)&active=&groupId= | OPER, EXEC, ADMIN | UserLookupDto[] (для назначения) | Н (UserController [Док 202]) |

### 14.8 Отчеты
| Метод и путь | Роли | Запрос -> ответ | Коды | Ист. |
|---|---|---|---|---|
| GET /api/reports/summary?start&end&granularity | ANALYST, ADMIN | -> ReportSummaryDto | 200; 400; 403 | Д |
| GET /api/reports/compare?start&end&compareStart&compareEnd&granularity | ANALYST, ADMIN | -> ReportComparisonDto | 200; 400; 403 | Н [Док 184] |
| GET /api/reports/export?start&end&granularity? | ANALYST, ADMIN | -> xlsx (`application/vnd.openxmlformats-officedocument.spreadsheetml.sheet`, `Content-Disposition`) | 200; 400; 403 | Д |

Параметры `start`, `end`, `compareStart`, `compareEnd`, `granularity` принимаются строками (`@RequestParam(required = false) String`) и разбираются вручную, чтобы ошибки собирались в один 400 `VALIDATION_FAILED` с полями и сообщениями contract-appendix.md, раздел Д (привязка к `LocalDate`/enum дала бы `MALFORMED_REQUEST` по первому параметру). Метод экспорта не объявляет `produces`: тип ответа задается в `ResponseEntity`, ошибки отдаются `application/problem+json`.

### 14.9 In-app уведомления [P1]
GET /api/notifications?unreadOnly=&page=&size= -> PageResponse<NotificationDto>; GET /api/notifications/unread-count -> UnreadCountDto; POST /api/notifications/{id}/read -> 204; POST /api/notifications/read-all -> 204. Роли: все, кроме ANALYST (уведомлений для аналитика документ не предусматривает [Док 153]).

### 14.10 Администрирование (только ADMIN; иначе 403 [Док 192])
| Метод и путь | Запрос -> ответ | Коды |
|---|---|---|
| GET /api/admin/users?q&role&active&page&size | -> PageResponse<UserDto> | 200 |
| POST /api/admin/users | UserCreateRequest -> UserCreatedResponse | 201; 400; 409 USERNAME_TAKEN, EMAIL_TAKEN; 422 MEMBER_NOT_EXECUTOR |
| GET /api/admin/users/{id} | -> UserDto | 200; 404 |
| PUT /api/admin/users/{id} | UserUpdateRequest -> UserDto | 200; 400; 409 LAST_ADMIN, EMAIL_TAKEN; 422 MEMBER_NOT_EXECUTOR |
| POST /api/admin/users/{id}/reset-password | -> PasswordResetResponse | 200 |
| GET /api/admin/categories | -> CategoryDto[] (дерево, включая неактивные) | 200 |
| POST /api/admin/categories | CategoryUpsertRequest -> CategoryDto | 201; 400; 409 CATEGORY_NAME_TAKEN; 422 CATEGORY_DEPTH_EXCEEDED |
| PUT /api/admin/categories/{id} | CategoryUpsertRequest -> CategoryDto | 200; 400; 409; 422 |
| DELETE /api/admin/categories/{id} | - | 204; 409 CATEGORY_IN_USE (есть заявки или подкатегории - деактивировать через PUT) |
| GET /api/admin/groups; POST; PUT /{id}; DELETE /{id} | GroupUpsertRequest -> GroupDto | 200/201/204; 409 GROUP_NAME_TAKEN, GROUP_IN_USE (есть незакрытые заявки группы); 422 MEMBER_NOT_EXECUTOR |
| GET /api/admin/settings; PUT | SettingsDto | 200; 400 |
| GET /api/admin/priority-matrix; PUT | PriorityMatrixDto | 200; 400 |
| GET /api/admin/calendar/schedule; PUT | WorkScheduleDto | 200; 400; 422 SCHEDULE_NO_WORKING_DAYS |
| GET /api/admin/calendar/exceptions?year= | -> CalendarExceptionDto[] (по дате; без `year` - текущий год в `APP_TIMEZONE`; `year` не 4 цифры - 400 `MALFORMED_REQUEST`) | 200 |
| PUT /api/admin/calendar/exceptions/{date} | CalendarExceptionDto -> CalendarExceptionDto (создать или заменить) | 200; 400 |
| DELETE /api/admin/calendar/exceptions/{date} | - | 204; 404 |
| GET /api/admin/notification-templates | -> NotificationTemplateDto[] | 200 |
| PUT /api/admin/notification-templates/{code} | TemplateUpdateRequest -> NotificationTemplateDto | 200; 400; 422 UNKNOWN_TEMPLATE_VARIABLE |
| POST /api/admin/notification-templates/{code}/preview | TemplateUpdateRequest -> TemplatePreviewResponse (тестовые данные) | 200; 422 |
| GET /api/admin/security-events?type&from&to&q&page&size | -> PageResponse<SecurityEventDto> | 200 |
| GET /api/admin/email-outbox?status&page&size [P1] | -> PageResponse<EmailOutboxDto> | 200 |
| POST /api/admin/email-outbox/{id}/retry [P1] | -> 204 (FAILED -> PENDING, attempts=0) | 204; 404; 422 EMAIL_NOT_FAILED (статус не FAILED; `last_error` сохраняется) |

Все эндпоинты этой таблицы - Н (документ говорит о 403 для админ-API [Док 192], но список не приводит); функции - [Док 155, 176, 192].

Деактивация пользователя [Док 155]: `active=false` -> `token_version+1`; незакрытые заявки, где он исполнитель, - `assignee_id=NULL` (группа сохраняется), событие ASSIGNEE_CHANGED; уведомления не отправляются (шаблона для деактивации нет, клиент их не ожидает) [Решение]. Смена роли и сброс пароля тоже увеличивают `token_version`.

- [Решение] У `User` стоит `@DynamicUpdate`: UPDATE пишет только измененные колонки. `token_version`, `password_hash` и `must_change_password` меняются под блокировкой строки (`findByIdForUpdate`, PESSIMISTIC_WRITE): изменение пользователя админом, сброс и смена пароля. Изменение админом берет блокировки в фиксированном порядке: сначала строки активных ADMIN (по id), затем редактируемый пользователь; этот порядок исключает дедлоки. `@Version` в `users` не добавляется, миграция не нужна.
- [Решение] Смена роли на любую, кроме EXECUTOR и OPERATOR, снимает пользователя с незакрытых заявок так же, как деактивация (событие ASSIGNEE_CHANGED, без уведомлений).
- [Решение] Перед назначением заявки на пользователя (назначение, принятие в работу, автоназначение) его строка блокируется `SELECT ... FOR UPDATE`, и проверка «активен и EXECUTOR/OPERATOR» выполняется по свежей строке (нативный скалярный запрос в обход кэша Hibernate). Назначение отклоняется (422 `INVALID_ASSIGNEE`); принятие в работу меняет статус без самоназначения; автоназначение оставляет только группу (ROUTING_FAILED).

## 15. Безопасность

- SecurityConfig [Док 202, 214-215]: stateless, CSRF выключен (токен в заголовке, cookie не используются), CORS не нужен (один origin через Nginx; при разработке - proxy Angular CLI). `JwtAuthenticationFilter` перед `UsernamePasswordAuthenticationFilter`.
- URL-правила - в этом порядке, действует первое совпадение (как `../frontend/src/mocks/rules/url-rules.ts`): `POST /api/auth/login` - permitAll; `/api/admin/**` - ADMIN; `/api/reports/**` - ANALYST, ADMIN; `POST /api/tickets/{id}/escalate` - ADMIN; `/api/tickets/**`, `/api/attachments/**` - REQUESTER, OPERATOR, EXECUTOR, ADMIN; `/api/groups`, `/api/users` - OPERATOR, EXECUTOR, ADMIN; `/api/priority-matrix` - OPERATOR, ADMIN; `/api/categories`, `/api/notifications/**` - REQUESTER, OPERATOR, EXECUTOR, ADMIN; прочее `/api/**` - authenticated; `/actuator/health`, `/error` - permitAll; `/swagger-ui.html`, `/swagger-ui/**`, `/v3/api-docs`, `/v3/api-docs/**` - permitAll всегда, при `SWAGGER_ENABLED=false` springdoc их не регистрирует -> 404 [Решение]; остальное - denyAll. Объектные проверки - `TicketAccessPolicy`.
- [Решение] Порядок проверок: токен (401) -> URL-правило роли (403 `FORBIDDEN`) -> смена пароля (403 `PASSWORD_CHANGE_REQUIRED`).
- [Решение] Все ответы 401 содержат `WWW-Authenticate: Bearer realm="helpdesk"` (RFC 9110 §15.5.2, RFC 6750); схема Bearer не вызывает диалог браузера, frontend заголовок не читает.
- JWT [Док 214]: HS256, ключ `JWT_SECRET` (>= 32 байт, иначе отказ старта), claims `sub`=username, `role`, `uid`, `ver`=token_version, `exp`=`JWT_EXPIRATION` мс (по умолчанию 86400000 = 24 ч). Фильтр загружает пользователя (кэш 30 с не нужен - 1 запрос по PK), отклоняет при `is_active=false`, несовпадении `ver` или роли. Просроченный/неверный токен -> 401 `TOKEN_EXPIRED`/`UNAUTHORIZED` (не 500 - дефект ВКР №5 [Док 304]).
- `mustChangePassword=true` -> все запросы, кроме `/api/auth/me` и `/api/auth/change-password`, - 403 `PASSWORD_CHANGE_REQUIRED` [P1].
- Пароли: BCrypt [Док 195, 215]; политика раздела 14.3.
- Ограничение входа [P1]: 5 неудачных попыток по username за 15 мин (по `security_event`) -> 429 с `Retry-After` до истечения окна; событие LOGIN_LOCKED.
- Журнал [Док 159]: `security_event` для входов (успех/неуспех), отказов 401/403 (через AuthenticationEntryPoint и AccessDeniedHandler), смен пароля, действий админа [P1]; дублируется в лог (Logback, уровень INFO/WARN). Для действий администратора `username` = логин администратора-актора; `details` - на русском, без паролей. Хранение 1 год, очистка ежедневным заданием [Решение]. `AuthenticationEntryPoint` и `AccessDeniedHandler` отвечают `application/problem+json` с `code` (UNAUTHORIZED/TOKEN_EXPIRED/FORBIDDEN/PASSWORD_CHANGE_REQUIRED). [Решение] `TOKEN_REJECTED` пишется, только если токен был предъявлен и отклонен; запрос без токена в БД не пишется. `PASSWORD_CHANGE_REQUIRED` не журналируется. Событие пишется в транзакции вызывающего; неудачный вход фиксируется через `noRollbackFor` [Решение].
- Токен на клиенте хранится в localStorage [Док 244]; риск XSS компенсируется: строгий CSP в Nginx, отсутствие `innerHTML` с пользовательскими данными, короткий срок жизни (24 ч), инвалидация через `token_version`.
- HTTPS [Док 159]: TLS в Nginx (раздел 19), HSTS. Секреты - только в переменных окружения (перечень - `.env.example`; на этапе Ф11 - `.env`/Secret Kubernetes) [Док 272-273]; значения по умолчанию для секретов допустимы только в профилях `dev` и `test` (непродакшен-значения).
- Заголовки ответа API: `Cache-Control: no-store` для `/api/**`.
- Ограничение тела JSON: фильтр отклоняет запрос с `Content-Type: application/json` и `Content-Length` > 1 МБ - 413, `code=MALFORMED_REQUEST`, `detail` «Слишком большой запрос.»; multipart - раздел 12.
- [Решение] Лимит JSON 1 МБ действует для `application/json` и `application/*+json`. Если `Content-Length` больше лимита, 413 возвращается сразу. Если `Content-Length` нет (chunked), тело читается через считающий поток; чтение сверх 1 МБ дает тот же 413 `MALFORMED_REQUEST` «Слишком большой запрос.».
- [Решение] Одновременно выполняется только одна попытка входа на логин (`pg_try_advisory_xact_lock(hashtext(lower(username)))` в транзакции входа). Параллельная попытка того же логина получает 429 `TOO_MANY_ATTEMPTS` с `Retry-After: 1` и в журнал не пишется. Блокирующая блокировка отклонена: ожидающие запросы держали бы соединения Hikari.
- [Решение] У `User` стоит `@DynamicUpdate`: UPDATE пишет только измененные колонки. `token_version`, `password_hash` и `must_change_password` меняются под блокировкой строки (`findByIdForUpdate`, PESSIMISTIC_WRITE): изменение пользователя админом, сброс и смена пароля. Изменение админом берет блокировки в фиксированном порядке: сначала строки активных ADMIN (по id), затем редактируемый пользователь; этот порядок исключает дедлоки. `@Version` в `users` не добавляется, миграция не нужна.

## 16. Ошибки

Формат - RFC 9457 `application/problem+json` (Spring `ProblemDetail`): `{ type, title, status, detail, instance, code, errors?: [{ field, message }], traceId }`. `detail` и `errors[].message` - на русском, готовы к показу. `traceId` = значение `X-Request-Id` (берется из запроса или генерируется; пишется в MDC и лог). Ошибки 409/422, относящиеся к полю формы, тоже заполняют `errors[]`; имена полей и вложенные пути - contract-appendix.md, раздел Б.

| HTTP | code | Когда |
|---|---|---|
| 400 | VALIDATION_FAILED | Bean Validation, неверные параметры, `errors[]` по полям |
| 400 | INVALID_SORT_FIELD | `sortBy` вне белого списка [Док 302] |
| 400 | MALFORMED_REQUEST | нечитаемый JSON, неверный тип/enum |
| 401 | UNAUTHORIZED, TOKEN_EXPIRED, INVALID_CREDENTIALS | [Док 208, 304] |
| 403 | FORBIDDEN, PASSWORD_CHANGE_REQUIRED | [Док 192, 208] |
| 404 | NOT_FOUND | |
| 405 | MALFORMED_REQUEST | HTTP-метод не поддерживается |
| 409 | VERSION_CONFLICT, USERNAME_TAKEN, EMAIL_TAKEN, CATEGORY_NAME_TAKEN, GROUP_NAME_TAKEN, CATEGORY_IN_USE, GROUP_IN_USE, LAST_ADMIN, ALREADY_RATED | |
| 413 | ATTACHMENT_TOO_LARGE | |
| 413 | MALFORMED_REQUEST | тело JSON больше 1 МБ (раздел 15) |
| 415 | ATTACHMENT_TYPE_NOT_ALLOWED | |
| 422 | INVALID_STATUS_TRANSITION, RESOLUTION_REQUIRED, COMMENT_REQUIRED, TICKET_CLOSED, TICKET_NOT_CLOSED, INVALID_ASSIGNEE, CATEGORY_INACTIVE, CATEGORY_DEPTH_EXCEEDED, UNKNOWN_TEMPLATE_VARIABLE, INVALID_CURRENT_PASSWORD, MEMBER_NOT_EXECUTOR, SCHEDULE_NO_WORKING_DAYS, EMAIL_NOT_FAILED | нарушение бизнес-правила при корректном запросе (разделение 400/422 - [Док 305]) |
| 429 | TOO_MANY_ATTEMPTS | |
| 500 | INTERNAL_ERROR | без стека и деталей в ответе; стек в лог с traceId |

Сопоставление исключений: `MethodArgumentNotValidException`, `HandlerMethodValidationException` -> 400 `VALIDATION_FAILED`; `MethodArgumentTypeMismatchException`, `HttpMessageNotReadableException`, `MissingServletRequestParameterException` -> 400 `MALFORMED_REQUEST`; `ObjectOptimisticLockingFailureException` -> 409 `VERSION_CONFLICT`; `MaxUploadSizeExceededException` -> 413 `ATTACHMENT_TOO_LARGE`; `NoResourceFoundException` -> 404 `NOT_FOUND`; `HttpRequestMethodNotSupportedException` -> 405 с `code=MALFORMED_REQUEST`. В каждом ответе заполнены `title`, `status`, `detail` (на русском), `code`.

- [Решение] `DataIntegrityViolationException` сопоставляется по имени ограничения: `ux_users_username_lower` -> 409 `USERNAME_TAKEN`; `ux_users_email_lower` -> 409 `EMAIL_TAKEN`; `ux_category_parent_name` -> 409 `CATEGORY_NAME_TAKEN`; `ux_executor_group_name` -> 409 `GROUP_NAME_TAKEN`; `ticket_category_id_fkey` и `category_parent_id_fkey` -> 409 `CATEGORY_IN_USE` (только для DELETE); любое другое ограничение -> 500 `INTERNAL_ERROR` с записью в лог.
- [Решение] Ошибка БД с SQLState класса `22` (data exception: нулевой байт, переполнение) без сопоставленного ограничения -> 400 `MALFORMED_REQUEST` «Некорректный запрос.», в лог пишется предупреждение.

Сериализация связей - только DTO (дефект ВКР №4, рекурсия Category [Док 300], не воспроизводится по построению).

## 17. Конфигурация (переменные окружения)

Документ [Док 274]: `DB_URL` (в Docker - jdbc:postgresql://postgres:5432/helpdesk; локально - профиль dev), `DB_USERNAME`, `DB_PASSWORD`, `JWT_SECRET`, `JWT_EXPIRATION`, `MAIL_HOST`, `MAIL_PORT`, `MAIL_USERNAME`, `MAIL_PASSWORD`, `MAIL_FROM`, `MAX_ASSIGNMENTS`; postgres: `POSTGRES_DB`, `POSTGRES_USER`, `POSTGRES_PASSWORD`.
Добавлены [Решение]: `APP_BASE_URL` (ссылки в письмах), `APP_TIMEZONE` (Europe/Moscow), `ADMIN_USERNAME`, `ADMIN_PASSWORD`, `ADMIN_EMAIL`, `MAIL_ENABLED` (true), `MAIL_SMTP_STARTTLS` (true), `ATTACHMENTS_DIR`, `ATTACHMENT_MAX_SIZE_MB`, `ATTACHMENT_ALLOWED_EXTENSIONS`, `SWAGGER_ENABLED` (false), `APP_DEMO_DATA` (false), `SLA_CHECK_INTERVAL` (60s), `LOG_LEVEL` (INFO).
`application.yml` связывает: `DB_URL -> spring.datasource.url`, `JWT_SECRET -> security.jwt.secret` [Док 273], `spring.jpa.open-in-view=false`, `spring.jpa.hibernate.ddl-auto=validate`, `server.jetty.threads.max=250`, `spring.datasource.hikari.maximum-pool-size=20` [Док 311], `server.shutdown=graceful`.
Каждая переменная раздела явно связывается в `application.yml` плейсхолдером со значением по умолчанию, где оно допустимо (`app.sla.check-interval: ${SLA_CHECK_INTERVAL:60s}`, `app.routing.max-assignments: ${MAX_ASSIGNMENTS:10}`, `app.demo-data: ${APP_DEMO_DATA:false}`, `app.timezone: ${APP_TIMEZONE:Europe/Moscow}` и т. д.); перечень - в `.env.example`.
Профили: `default` (prod; секреты без значений по умолчанию), `dev`, `test`.
- `dev` (`application-dev.yml`, локальная разработка без переменных окружения): `DB_URL=jdbc:postgresql://localhost:5432/helpdesk`, `DB_USERNAME=helpdesk`, `DB_PASSWORD=helpdesk`, `JWT_SECRET` - фиксированная dev-строка >= 32 байт, `ADMIN_USERNAME=admin`, `ADMIN_PASSWORD=Admin2026`, `ADMIN_EMAIL=admin@helpdesk.local`, `APP_BASE_URL=http://localhost:4200`, `MAIL_ENABLED=false` (письма остаются PENDING; для проверки - Mailpit: `brew install mailpit`, `MAIL_ENABLED=true MAIL_HOST=localhost MAIL_PORT=1025 MAIL_SMTP_STARTTLS=false`), `SWAGGER_ENABLED=true`, `APP_DEMO_DATA=true`, `ATTACHMENTS_DIR=./data/attachments`. Любое значение переопределяется переменной окружения. Запуск: `./gradlew bootRun --args='--spring.profiles.active=dev'` (без PostgreSQL приложение не стартует - это ожидаемо, писать код это не мешает).
- `test` - раздел 18.1.
- `.env.example` - перечень всех переменных с комментариями (Spring его не читает; используется на этапе Ф11).
- [Решение] Профиль `default`: `server.forward-headers-strategy=native` (backend доступен только через Nginx; в `dev` - `none`); `mail.smtp.starttls.required` следует `MAIL_SMTP_STARTTLS`; `APP_BASE_URL` обязательна (без значения по умолчанию).
- [Решение] Nginx перед backend обязан задавать `proxy_set_header X-Forwarded-For $remote_addr;` (перезапись, а не `$proxy_add_x_forwarded_for`), `proxy_set_header Forwarded "";`, `proxy_set_header X-Forwarded-Proto $scheme;`, `proxy_set_header X-Forwarded-Host $host;`. Причина: Jetty `native` берет `Forwarded` и самый левый адрес X-Forwarded-For.
- [Решение] В `dev` STARTTLS используется по возможности (`mail.smtp.starttls.required: false`). `APP_BASE_URL`, заданная пустой или не начинающаяся с `http://`/`https://`, - ошибка старта.

## 18. Тестирование

Пирамида [Док 279-290]:
- Модульные (Spock, `src/test/groovy`, без Spring): `TicketStatusMachine` (все пары x роли), `TicketAccessPolicy`, `LoadBalancedRoutingStrategy` (минимум, равенство по last_assigned_at, порог, пусто, подкатегория без групп), `WorkingTimeCalculator` (старт вне рабочего времени, перерыв, выходные, исключения, переход через праздники, пустой календарь -> исключение, минуты длиннее дня), автозакрытие, `SlaCalculator` (коэффициенты, наследование), вычисление `SlaState`, `TemplateRenderer` (экранирование, неизвестная переменная), `PriorityMatrix`, номер заявки.
- Интеграционные (JUnit, `src/integrationTest/java`, JVM Test Suite `integrationTest`): локальный PostgreSQL 17, отдельная БД `helpdesk_test` + Flyway (раздел 18.1), `@SpringBootTest(webEnvironment = RANDOM_PORT)` [Док 285-286], HTTP-клиент - `RestTestClient` (`@AutoConfigureRestTestClient`); GreenMail [Док 287] (встроенный, без Docker); фиксированный `MutableClock`.
  - Аутентификация: успех; неверный пароль 401; неактивный 401; просроченный токен 401 (не 500); изменение token_version -> 401; лимит попыток 429.
  - RBAC: параметризованная матрица (эндпоинт x роль -> ожидаемый код), включая «оператор не получает отчет» и «заявитель не меняет статус чужой заявки» [Док 287].
  - Сквозной жизненный цикл: создание -> маршрутизация -> принять -> уточнение -> ответ заявителя (авто IN_PROGRESS) -> решено -> возврат с комментарием -> решено -> подтверждение; история и события.
  - Маршрутизация конкурентно: 20 параллельных создания в одной категории при 3 исполнителях - распределение отличается не более чем на 1, порог соблюден [Док 298].
  - SLA: продвижение часов -> предупреждение, нарушение с `breached_at = due_at`, сводка операторам; автозакрытие по календарю.
  - Outbox: SMTP (GreenMail) остановлен -> письма PENDING с ростом attempts; запущен -> SENT.
  - Отчеты: фикстура с известными значениями -> точные числа всех блоков ReportSummaryDto; экспорт xlsx читается POI, листы и заголовки как в разделе 13; кэш для периода > 31 дня.
  - Вложения: лимиты 413/415, видимость внутренних, скачивание с заголовками.
  - Сортировка: `sortBy=nonExistentField` -> 400 [Док 302].
- Архитектура [P1]: ArchUnit (controller не зависит от repository; entity не в сигнатурах контроллеров).
- Покрытие JaCoCo [Док 292-296]: порог сборки >= 75% строк для `..service..` классов, исключения - config, dto, entity; цель общего покрытия 80%.
- Нагрузка (JMeter, `load/helpdesk.jmx`) [Док 288, 307]: login (JSON Extractor) -> список с фильтрами -> карточка -> комментарий -> сводка; Uniform Random Timer 1-3 с; профили 30 (требование), 50/150/300 (как в ВКР). Критерий: при 30 пользователях p95 стандартных операций <= 2 с, ошибок 0%, пропускная способность >= 100 req/s [Док 157]. JMeter ставится при необходимости: `brew install jmeter`. [Решение] Ф9: критерий уточнен: при 30 пользователях: p95 стандартных операций <= 2 с, ошибок 0%; пропускная способность >= 100 req/s — на профиле `-Jusers=300` (таймер 1-3 с перед каждым запросом ограничивает поток ~N/(2 с + время ответа), при 30 пользователях ~15 req/s). Сценарий и таймеры не меняются; нагрузочный тест запускается на отдельной (пересоздаваемой) базе.
- API-коллекция Postman [Док 289]: `docs/postman/helpdesk.postman_collection.json` (Auth, Tickets, Comments, Reports, Admin); прогон Newman [P2].

### 18.1 Проверки без БД и с БД [Решение]

PostgreSQL на машине разработчика может отсутствовать; это не блокирует написание кода.

- Без БД (всегда): `./gradlew check` = компиляция `main`, `test`, `integrationTest`; модульные тесты (`src/test/groovy`, `src/test/java`) и ArchUnit. Модульные тесты не поднимают Spring-контекст и не обращаются к БД (репозитории - моки/стабы). [Решение] Исключение - срезы `@WebMvcTest` (JUnit, `src/test/java`): они входят в `check`, поднимают только веб-контекст, без БД. Зеленый `check` обязателен в конце каждого шага.
- С БД: `./gradlew integrationTest` - отдельная задача, в `check` не входит. Нужны переменные `TEST_DB_URL` (например `jdbc:postgresql://localhost:5432/helpdesk_test`), `TEST_DB_USERNAME`, `TEST_DB_PASSWORD` (по умолчанию `helpdesk`/`helpdesk`). Без `TEST_DB_URL` задача сразу падает с понятным сообщением; тихий пропуск (`@Disabled*`, assumptions) запрещен.
- Базы: `helpdesk` - для `bootRun` (профиль dev), `helpdesk_test` - только для тестов (очищается тестами). Тесты никогда не подключаются к `helpdesk`.
- Профиль `test` (`src/integrationTest/resources/application-test.yml`): datasource из `TEST_DB_*`; `spring.flyway.clean-disabled=false`; почта - на GreenMail; `APP_DEMO_DATA=false`; планировщики выключены (`app.scheduling.enabled=false`, `@EnableScheduling` в отдельном конфиге с `@ConditionalOnProperty(name = "app.scheduling.enabled", havingValue = "true", matchIfMissing = true)`); `security.jwt.secret` - фиксированная тестовая строка >= 32 байт; `ADMIN_USERNAME`/`ADMIN_PASSWORD`/`ADMIN_EMAIL` = `it-admin`/`ItAdmin2026`/`it-admin@helpdesk.local` (иначе контекст не стартует, разделы 6 и 17); `ATTACHMENTS_DIR=build/it-attachments`; `APP_BASE_URL=http://localhost:4200`; профиль включается `@ActiveProfiles("test")` на `IntegrationTestBase`; задания SLA, автозакрытия и outbox тесты вызывают напрямую.
- Схема и изоляция: при старте тестового контекста `flyway.clean()` + `flyway.migrate()` (бин `FlywayMigrationStrategy` только в профиле test). Перед каждым тестом базовый класс `IntegrationTestBase` выполняет `TRUNCATE` всех таблиц схемы `public`, кроме `flyway_schema_history`, с `RESTART IDENTITY CASCADE`, затем повторно выполняет `db/migration/V10__seed_reference_data.sql` и `V11__seed_categories.sql` (`ResourceDatabasePopulator`); seed-скрипты повторяются только когда они уже существуют (с Ф2). Пользователей тест создает сам (фикстуры); администратор из `AdminBootstrapRunner` после очистки не используется.
- Пока PostgreSQL не установлен: интеграционные тесты фазы пишутся вместе с кодом и только компилируются; в CLAUDE.md («Статус фаз») фаза отмечается «интеграционные тесты не прогонялись». Перед интеграцией с frontend все такие фазы прогоняются.
- JaCoCo: `jacocoTestReport` и `jacocoTestCoverageVerification` учитывают данные обеих задач (`test`, `integrationTest`); порог 75% проверяется только при прогоне с БД.

`build.gradle.kts` (фрагмент; точный механизм отказа):
```kotlin
val testDbUrl = providers.environmentVariable("TEST_DB_URL")

testing {
    suites {
        val test by getting(JvmTestSuite::class) { useJUnitJupiter() }
        register<JvmTestSuite>("integrationTest") {
            useJUnitJupiter()
            dependencies {
                implementation(project())
                // + spring-boot-starter-test, spring-boot-starter-webmvc-test, GreenMail
            }
            targets.all {
                testTask.configure {
                    shouldRunAfter(tasks.named("test"))
                    doFirst {
                        if (testDbUrl.orNull.isNullOrBlank()) {
                            throw GradleException(
                                "Интеграционные тесты требуют PostgreSQL: задайте TEST_DB_URL (см. docs/START.md)")
                        }
                    }
                }
            }
        }
    }
}
tasks.named("check") { dependsOn("integrationTestClasses") }
```

## 19. Развертывание (отложенный этап Ф11: Docker, Kubernetes)
Этап выполняется после готовности backend (Ф0-Ф9) и не блокирует разработку. Ниже - исходные решения для Docker Compose, ориентир для Ф11; манифесты Kubernetes проектируются на Ф11 отдельным планом. Пути ниже даны относительно `backend/`. Конфигурация Nginx и скрипт самоподписанного сертификата находятся в корне проекта: `../nginx/default.conf`, `../scripts/dev-cert.sh`. Testcontainers можно добавить на этом этапе.

`Dockerfile` (в `backend/`) [Док 265-267]: стадия build `eclipse-temurin:21-jdk-jammy`: копирование wrapper и `build.gradle.kts`/`settings.gradle.kts` -> `./gradlew dependencies --no-daemon` (кэш слоя) -> исходники -> `./gradlew bootJar -x test --no-daemon`; стадия run `eclipse-temurin:21-jre-jammy`: установка `curl` (healthcheck), непривилегированный пользователь, JAR из `build/libs/`, `ENTRYPOINT ["java","-XX:MaxRAMPercentage=75","-jar","/app/helpdesk.jar"]`.

`docker-compose.yml` [Док 269-275]:
- сеть `helpdesk-network` (bridge); тома `postgres-data` (-> `/var/lib/postgresql/data`), `attachments-data` (-> `/data/attachments`) [Решение].
- `postgres`: `postgres:17`, env `POSTGRES_*`, healthcheck `pg_isready -U $POSTGRES_USER -d $POSTGRES_DB`, без проброса портов.
- `backend`: build `.` (каталог `backend/`), env из `.env`, `depends_on: postgres: condition: service_healthy`, healthcheck `curl -fsS http://localhost:8080/actuator/health`, без проброса портов, лимиты 2 CPU / 1 ГБ [Док 306].
- `frontend`: build из `../frontend` (путь контекста уточняется на Ф11), порты `80:80`, `443:443`, тома `../nginx/default.conf:/etc/nginx/conf.d/default.conf:ro`, `../nginx/certs:/etc/nginx/certs:ro`, `depends_on: backend: condition: service_healthy` (закрывает «декларацию» [Док 270]).
- у всех `restart: unless-stopped` [Док 271]; логирование `json-file` с `max-size: 10m`, `max-file: 5` [Решение].
- `docker-compose.dev.yml`: postgres на `127.0.0.1:5432`, Mailpit (`axllent/mailpit`, SMTP 1025, UI 8025) [P1].

Nginx (`../nginx/default.conf`, детали - в plan_frontend): 80 -> 301 на 443; 443 TLS (`ssl_certificate /etc/nginx/certs/fullchain.pem`); `location ^~ /api/` - прокси на `backend:8080` с `X-Forwarded-*`, `X-Request-Id`; `client_max_body_size 55m`; `location ^~ /swagger-ui/` и `^~ /v3/api-docs` проксируются всегда (при `SWAGGER_ENABLED=false` backend отвечает 404); `resolver 127.0.0.11` + переменная в `proxy_pass` (Nginx стартует без backend); SPA `try_files $uri $uri/ /index.html`; gzip; кэш [Док 263-264].

Процедуры [Док 276]: первичная установка - Docker Engine + Compose plugin, перенести `backend/` (с `docker-compose.yml` и `.env`), `frontend/` и `nginx/` с сохранением расположения -> `docker compose up -d --build` из `backend/`; обновление - `docker compose build backend frontend && docker compose up -d --no-deps backend frontend`.
Резервное копирование [P1]: `scripts/backup.sh` (`docker compose exec -T postgres pg_dump -Fc` + архив тома вложений, хранение 14 копий), запуск по cron ежедневно; `scripts/restore.sh`; описание в README (RPO 24 ч - [Решение], подтвердить).

## 20. Нефункциональные требования и их проверка

| НФТ | Источник | Как обеспечивается | Проверка |
|---|---|---|---|
| Отклик <= 2 с при 30 польз.; >= 100 req/s | [Док 157] | индексы, пагинация, кэш отчетов, пул 20, Jetty 250 | JMeter (раздел 18) |
| Доступность >= 99% в рабочие часы | [Док 158] (арифметика «44 мин» в тексте неверна, см. facts 20.1 (`reference/project_facts.md`: в пакет не входит и в проекте frontend не найден, для разработки не требуется) п.25; целевое значение - 99%) | restart policy, healthchecks, graceful shutdown, обновление без остановки БД | ручная проверка рестарта; мониторинг health |
| Очередь писем при сбое SMTP | [Док 158] | `email_outbox` | интеграционный тест |
| Восстановление без потери данных | [Док 158] | том Postgres, транзакции, бэкап | Ф11: `docker compose restart` -> данные на месте |
| Логин/пароль, хеш, RBAC, HTTPS, журнал | [Док 159] | разделы 7, 15 | RBAC-тесты; Ф11: `curl -I http://...` -> 301 на https |
| Без обучения, <= 5 мин освоения; Chrome/Firefox/Edge; от 1366x768 | [Док 160] | plan_frontend | юзабилити-проверка, e2e |
| Новые категории, SLA, шаблоны без кода | [Док 161] | админ-API | интеграционные тесты |
| Linux + Docker, одна команда; перенос данных средствами PostgreSQL | [Док 162] | Compose; pg_dump/pg_restore | Ф11: чистая ВМ, `docker compose up -d --build` |

Проверки с `docker compose` и HTTPS выполняются на этапе Ф11; до него - локально: `bootRun` (профиль dev), перезапуск приложения -> данные на месте.

## 21. Дорожная карта

Каждая фаза завершается зеленым `./gradlew check` (без БД) и проверками раздела 22; интеграционные тесты фазы пишутся всегда и прогоняются `./gradlew integrationTest`, когда доступен PostgreSQL (раздел 18.1). Docker, Docker Compose, Testcontainers и Kubernetes до Ф11 не используются.

Ф0. Каркас (1-2 дня).
- Gradle Kotlin DSL, toolchain 21, зависимости раздела 4, Jetty, `application.yml`, профили, `Clock`, RequestIdFilter, GlobalExceptionHandler (ProblemDetail), OpenAPI, Actuator health. Spike Spock 2.4 на JUnit Platform из Boot 4 (решение по разделу 4). Плагин `groovy` для `src/test/groovy`. В spike - проверочный спек с `@SpringBootTest` (минимальная конфигурация без БД) на `spock-core`/`spock-spring` `2.4-groovy-5.0` и версиях из Boot (раздел 4); при неудаче - запасной вариант раздела 4. Тестовый HTTP-клиент - `RestTestClient` (`@AutoConfigureRestTestClient`); состав тестовых зависимостей для него подтверждается здесь. Gradle глобально не установлен: каркас с Gradle Wrapper получить из Spring Initializr (start.spring.io: Gradle - Kotlin, Java 21, последняя стабильная Spring Boot 4.x), затем привести `build.gradle.kts` к разделу 4 и 18.1; если Initializr недоступен - `brew install gradle` и `gradle wrapper`.
- V1-V2, `AdminBootstrapRunner`, профили `dev`/`test` (раздел 17, 18.1), задача `integrationTest` с отказом без `TEST_DB_URL`, `.env.example`, `.gitignore`.
- [Решение] jjwt и spring-boot-starter-security - Ф1, mail и GreenMail - Ф6, Caffeine и POI - Ф7; в Ф0 BCrypt из spring-security-crypto.
- Критерий: `./gradlew check` зеленый без БД; `./gradlew integrationTest` без `TEST_DB_URL` падает с сообщением раздела 18.1. При установленном PostgreSQL: `./gradlew bootRun --args='--spring.profiles.active=dev'` стартует, `curl -s http://localhost:8080/actuator/health` -> `UP`, `flyway_schema_history` содержит V1-V2, администратор создан; `./gradlew integrationTest` зеленый.

Ф1. Аутентификация и пользователи.
- V3-V9 (по порядку версий): все остальные миграции схемы создаются здесь, следующие фазы только используют эти таблицы; любое позднейшее изменение схемы получает новую, более высокую версию (Flyway `outOfOrder=false`) [Решение].
- JwtService, JwtAuthenticationFilter, SecurityConfig (правила раздела 15), AuthController (login, me, change-password), token_version, mustChangePassword, лимит попыток, `security_event`, Admin users API (CRUD, reset-password, деактивация с проверкой LAST_ADMIN).
- [Решение] Также в Ф1: `GET /api/admin/security-events`, фильтр размера JSON-тела, ежедневная очистка журнала (раздел 15).
- Критерий: интеграционные тесты аутентификации и `/api/admin/users`; без токена 401, не-ADMIN 403 [Док 192, 208].

Ф2. Справочники и настройки.
- V10, V11 (seed): категории (дерево, глубина 2, наследование SLA), группы (участники, категории), `/api/categories`, `/api/groups`, `/api/users`, settings, priority-matrix (админ и `GET /api/priority-matrix`), calendar (schedule, exceptions), CalendarService, WorkingTimeCalculator (+ модульные тесты).
- Критерий: CRUD-тесты; глубина 3 -> 422; не-исполнитель в группе -> 422 `MEMBER_NOT_EXECUTOR`; календарь без рабочих дней -> 422 `SCHEDULE_NO_WORKING_DAYS`; `GET /api/priority-matrix`: OPERATOR 200, EXECUTOR 403; тесты WorkingTimeCalculator зеленые.
- [Решение] Реализация Ф2: enum'ы `TicketPriority` и `ImpactLevel` лежат в `com.helpdesk.ticket.entity`, в Ф3 их использует Ticket. `priority_matrix` (составной ключ из двух PG enum) читается и пишется через `JdbcTemplate`, остальные таблицы - через JPA. Валидация запросов категорий, групп, настроек, матрицы и календаря пишется вручную в сервисах, без `@Valid`: один 400 `VALIDATION_FAILED` со всеми ошибками, поля и сообщения - как в моке. Расчет `auto_close_at` (раздел 10) переносится в Ф5, вместе с AutoCloseJob. Кэш календаря сбрасывается после коммита изменяющей транзакции. `IntegrationTestBase` сбрасывает кэш календаря после пересидирования. Уникальность имен категорий и групп без учета регистра проверяется в Java (`toLowerCase(Locale.ROOT)`), так как `lower()` в PostgreSQL зависит от LC_CTYPE базы; уникальные индексы остаются защитой от гонки. Базы по-прежнему создаются с `ru_RU.UTF-8`, проверка в Java - страховка на случай базы с другой локалью.

Ф3. Ядро заявок.
- Таблицы V4-V5 (созданы в Ф1): создание (номер, приоритет по правилу #4, расчет SLA-сроков), список (Specification: видимость, фильтры, `q`, сортировка с белым списком), карточка с `allowedTransitions`/`permissions`, статусная машина, комментарии (внутренние, авто-возврат из AWAITING), история, события, классификация, назначение, ручная эскалация (уведомление - Ф6), оценка, счетчики, оптимистическая блокировка, first_response.
- [Решение] Деактивация пользователя снимает его с незакрытых заявок (раздел 14.10).
- [Решение] Реализация Ф3: в Ф3 входят вычисление `SlaState`, фильтр `sla` и пересчет SLA-сроков при классификации (нужны DTO, счетчикам и классификации); в Ф5 остаются SlaMonitoringService, AutoCloseJob и `auto_close_at` (до Ф5 переход #4 оставляет `auto_close_at = NULL`). Доменные события (`Ticket*Event`) в Ф3 не публикуются: слушателей нет до Ф6, публикацию добавляет Ф6. Маршрутизации в Ф3 нет: созданная заявка без исполнителя и группы; Ф4 добавляет вызов `RoutingService` в создание и классификацию. `Ticket`, `TicketComment`, `TicketStatusHistory`, `TicketEvent` хранят внешние ключи как `Long` без JPA-связей; ссылки в DTO собираются пакетной загрузкой (категории и группы - `findAll()`, пользователи - `findAllById`). Поиск `q`: функция Hibernate `fts_match` (FunctionContributor) раскрывается в подзапрос по `search_vector` с `websearch_to_tsquery('russian', ...)`; колонка `search_vector` в сущности не отображается. `version` - Hibernate `@Version`: растет, когда строка заявки реально изменилась (мок увеличивает всегда); переданный `version` сравнивается явно до изменений -> 409. Отсутствующие в JSON ключи `assigneeId`, `groupId`, `categoryId` трактуются как `null` (мок дает 400; клиент всегда передает оба ключа). Автовозврат AWAITING_REQUESTER -> IN_PROGRESS комментарием заявителя пишет историю с `comment_id = NULL` (как мок). Деактивация пользователя снимает его с незакрытых заявок (раздел 14.10), событие ASSIGNEE_CHANGED (actor = администратор, old = ФИО, new = null); группа сохраняется.
- Критерий: тест матрицы переходов x ролей; сквозной сценарий раздела 18; видимость для каждой роли; эскалация: ADMIN 200, прочие 403, статус не меняется; цепочка AWAITING_REQUESTER -> CLOSED тремя переходами оператором; `sortBy=nonExistentField` -> 400.

Ф4. Маршрутизация.
- RoutingService, LoadBalancedRoutingStrategy (SQL раздела 9), повторная маршрутизация при смене категории, `last_assigned_at`.
- [Решение] Реализация Ф4: блокировка кандидатов - `FOR NO KEY UPDATE OF u`, а не `FOR UPDATE`: `FOR UPDATE` конфликтует с `FOR KEY SHARE`, который PostgreSQL берет на строку `users` при проверке FK в любой параллельной вставке `ticket`/`comment`/`ticket_event`/`ticket_status_history`/`user_group`, ссылающейся на исполнителя (лишние ожидания и риск дедлока); `FOR NO KEY UPDATE` взаимно исключает маршрутизации и `UPDATE users`, но не FK-проверки; порядок `ORDER BY u.id` сохраняется (маршрутизации с пересекающимися кандидатами не дедлочат). SQL маршрутизации выполняется через `NamedParameterJdbcTemplate` (списки - `IN (:list)`, пустой список - без запроса), а не native-запросами `EntityManager`: нет неявного auto-flush заявки до блокировки пользователей; `last_assigned_at` пишется тем же JDBC (`UPDATE users ...`), сущность `User` не загружается (нет перезаписи устаревшей сущности). Нагрузка и `last_assigned_at` читаются после получения блокировок (`last_assigned_at` возвращает сам блокирующий SELECT - это последняя закоммиченная версия строки); параллельные создания дополнительно сериализуются строкой `ticket_number_counter` (берется раньше блокировки пользователей; обратного порядка нигде нет). `RoutingResult(Long assigneeId, String assigneeName, Long groupId, String groupName)` вместо `(User, ExecutorGroup)` раздела 9. События: ROUTING_FAILED с `newValue` «Не указана категория» (категории нет) или «Нет доступных исполнителей» (нет групп/кандидатов/все на пороге); AUTO_ASSIGNED с `newValue` «ФИО (группа)»; `actor = null`, `oldValue = null`, `createdAt = now`; маршрутизация - не первая реакция; группа кандидата - минимальный id среди его групп из шага 2. Маршрутизация в создании выполняется после INSERT (раздел 9): у автоназначенной заявки в ответе `version = 1` (мок дает 0; клиент берет `version` из ответа). Остаточный дедлок (повторная маршрутизация при классификации против параллельного ручного назначения/принятия той же заявки: разный порядок блокировок `users`/`ticket` в Ф3-коде) PostgreSQL прерывает (40P01); `PessimisticLockingFailureException` отображается в 409 `VERSION_CONFLICT` (как оптимистический конфликт), а не 500. Вне объема: уведомления операторам о ROUTING_FAILED (Ф6), маршрутизация по тексту, проверка соответствия исполнителя группе при ручном назначении.
- Критерий: модульные тесты алгоритма; конкурентный тест 20 параллельных созданий.

Ф5. SLA и автозакрытие.
- SlaMonitoringService, AutoCloseJob, вычисление SlaState, фильтр `sla`, пересчет при классификации.
- Критерий: интеграционные тесты с MutableClock (предупреждение на 80%, нарушение с точным временем, повторное открытие и повторное решение после срока, автозакрытие через 3 рабочих дня с учетом выходных).
- [Решение] Реализация Ф5: блокировки заданий - `FOR NO KEY UPDATE SKIP LOCKED` (не `FOR UPDATE`: тот конфликтует с `FOR KEY SHARE` от FK-проверок при параллельных вставках comment/ticket_event/history); одна транзакция на прогон, без REQUIRES_NEW; батч 500 на каждый проход за прогон, остаток - следующим прогоном. Отметки SLA ставятся JDBC-оператором `UPDATE ... RETURNING` без изменения `version` и `updated_at` (отметка - не изменение заявки пользователем; клиент не получает ложный 409); чтобы параллельная пользовательская транзакция с прочитанной ранее сущностью не затерла отметки, `Ticket` получает `@DynamicUpdate` (UPDATE пишет только измененные колонки). Автозакрытие идет через сущность: `version` растет; параллельное действие пользователя над той же заявкой получает 409 `VERSION_CONFLICT` (явная проверка или `OptimisticLockingFailureException`). Отметки и события - только для активных статусов (NEW, IN_PROGRESS, AWAITING_REQUESTER); предупреждение и нарушение могут появиться в одном прогоне (после простоя) - оба события, предупреждение первым. События SLA: `actor = null`, `oldValue = null`, `newValue = RESPONSE|RESOLUTION`, `createdAt = now`; нарушение = срок (`*_breached_at = *_due_at`), предупреждение = `now`. Доменные события и сводка операторам не публикуются (Ф6). История автозакрытия: `changed_by = NULL`, `comment_id = NULL`; первая реакция не фиксируется. `auto_close_at` = `SlaCalculator.autoCloseAt(resolvedAt)` = `WorkingTimeCalculator.addWorkingDays(resolvedAt, settings.autoCloseWorkingDays())` по алгоритму раздела 10; вычисляется при каждом переходе #4 (в том числе повторном). Интервал AutoCloseJob - фиксированные 5 минут (без новой переменной окружения); SLA - `${app.sla.check-interval}` (`application.yml`). Интеграционные тесты: `MutableClock` - `@Primary` бин `Clock` из тестовой конфигурации; по умолчанию идет системное время (с точностью до микросекунды), сбрасывается после каждого теста. Вне объема: уведомления и сводка (Ф6), блокировка заявки при пользовательских мутациях, пауза SLA. Принятый остаток гонки: классификация, читавшая заявку до отметки задания, не сбросит эту отметку (нет повторного предупреждения по новому сроку).

Ф6. Уведомления.
- Таблицы уведомлений (V7, созданы в Ф1, раздел 6) и 13 шаблонов по умолчанию из V10 (Ф2); TemplateRenderer, NotificationService (AFTER_COMMIT, async), EmailOutboxSender, in-app API, admin templates API (+ preview), email-outbox API.
- Критерий: GreenMail получает письма для каждого события таблицы раздела 11; при остановленном SMTP письма копятся и уходят после восстановления; ошибка рендеринга не откатывает смену статуса.
- [Решение] Реализация Ф6: слушатель - отдельный бин `NotificationEventListener` (`@Async("notificationExecutor")` + `@TransactionalEventListener(AFTER_COMMIT)`, без `@Transactional`), он вызывает `NotificationService` (`@Transactional`, REQUIRED - новая транзакция в потоке исполнителя); не REQUIRES_NEW на слушателе: Spring 6.1+ запрещает REQUIRED на `@TransactionalEventListener`, а синхронный REQUIRES_NEW держал бы два соединения на запрос. Ошибка обработки пишется в лог (ERROR), основная транзакция уже закоммичена. `notificationExecutor` - один поток, очередь 10000, `AbortPolicy`: события обрабатываются в порядке коммита; переполнение - потеря уведомления с записью в лог, ответ клиенту не меняется. События публикуются внутри транзакции сервиса после `support.finish(...)`; уведомление о назначении при классификации - только если повторная маршрутизация изменила исполнителя или группу; `AutoCloseJob` публикует смену статуса (actor = null) - заявитель получает TICKET_CLOSED_REQUESTER (мок автозакрытие не моделирует); деактивация, оценка и внутренние комментарии - без событий. Рендеринг при отправке строгий: неизвестная переменная - `IllegalStateException`, уведомления события не создаются; значения вставляются буквально, HTML-экранирования нет (text/plain). Объединение писем [P1] реализовано; для него `V12__email_outbox_template_code.sql` добавляет `email_outbox.template_code`. `EmailOutboxSender` захватывает пачку одним оператором `FOR UPDATE SKIP LOCKED` с арендой (`next_attempt_at = now + 10 мин`), отправляет вне транзакции, итог по строке - отдельным UPDATE с условием `status = 'PENDING'`; блокировки не держатся во время SMTP; `FOR UPDATE` допустим, так как на `email_outbox` нет внешних ключей, ссылающихся на нее. После первой ошибки пачка прерывается, остальные захваченные строки возвращаются без изменения attempts; ошибка: n = attempts+1, пауза `min(2^n, 60)` мин, при n >= 10 - FAILED; успех: SENT, `sent_at`, attempts+1, `last_error` не меняется. `management.health.mail.enabled=false`; `spring.task.scheduling.pool.size=3`; таймауты SMTP 10 с. `notification.created_at` и `email_outbox.created_at`/`next_attempt_at` = `occurredAt` события (+60 с для TICKET_STATUS_CHANGED_REQUESTER); подпись `status` - по `event.to`. Сводка SLA: строка на заявку `- {number} «{title}»: {ответить до | решить до ...} (нарушен | под угрозой)`; при отметках обоих видов нарушение важнее, при равенстве - RESPONSE; порядок - по `number`; одно SLA_WARNING и одно SLA_BREACHED на заявку за прогон. `title`/`subject` усекаются до 255, in-app `body` - до 1000 кодовых точек. Вне объема: персональные настройки уведомлений, HTML-письма, MDC в потоке уведомлений, кластер.

Ф7. Аналитика и экспорт.
- ReportService (SQL раздела 13, REPEATABLE READ, Caffeine), ReportController, ReportExportService (POI).
- Сравнение периодов (`GET /api/reports/compare`).
- Критерий: тест на фикстуре с точными значениями (в том числе обе сводки сравнения); xlsx с 5 листами и правильным именем файла; OPERATOR -> 403.
- [Решение] Реализация Ф7: SQL только выбирает строки (2 native-запроса, JDBC), вся агрегация - в Java (`ReportAggregator`), `generate_series`/`FILTER` раздела 13 не используются. Транзакция программная (`TransactionTemplate`, REPEATABLE_READ, readOnly) внутри `ReportService`, кэш проверяется вне транзакции. `ReportSummaryCache` (Caffeine, TTL 1 ч, до 100 записей, без инвалидации) используется только для summary и export при периоде > 31 дня; compare считает обе сводки из одного снимка без кэша. Поэтому для периодов длиннее 31 дня summary может отставать от compare (никогда не кэшируется) до 1 часа. Нарушения - только по `response_breached_at`/`resolution_breached_at IS NOT NULL`. Ширина колонок xlsx считается вручную (длина текста + 2, от 10 до 80 символов), без `autoSizeColumn`. Подписи приоритетов - `TemplateVariables.PRIORITY_LABEL`; сортировка названий - `Collator` для ru-RU.

Ф8. Вложения.
- FileStorage, AttachmentService/Controller (таблица `attachment` - V8, создана в Ф1).
- Критерий: тесты лимитов, видимости, заголовков скачивания; файлы сохраняются после перезапуска приложения.

Ф9. Эксплуатация и качество.
- ArchUnit, JaCoCo-порог, JMeter-план и прогон, Postman-коллекция, README (локальный запуск, переменные), демо-данные.
- Критерий: НФТ раздела 20, не требующие Docker, проверены; `./gradlew check` и `./gradlew integrationTest jacocoTestCoverageVerification` зеленые; отчет JMeter приложен в `docs/`.
- [Решение] Реализация Ф9:
  - ArchUnit `com.tngtech.archunit:archunit:1.5.1` (ядро, не `archunit-junit5`: его движок собран под JUnit Platform 1.x, проект на JUnit 6.1.3); правила - обычный тест JUnit Jupiter.
  - [Решение] Ф9: ArchUnit (`ArchitectureRulesTest`) проверяет: controller не зависит от repository; публичные методы controller не содержат JPA-сущностей в сигнатуре; нет циклов между пакетами `com.helpdesk.<модуль>.<слой>`, кроме трех задокументированных допущений: `routing.. -> ticket..` (маршрутизация пишет события заявки); `user.service -> ticket.service` (деактивация снимает пользователя с заявок); `auth.security -> auth.service` (`JwtAuthenticationFilter` использует `JwtService`; `AuthUser` - общий принципал сервисов). Для устранения циклов `ReportTicketRow` перенесен в `report.repository`, `AutoCloseJob` - в `ticket.service`. Чтение чужих репозиториев (код Ф2-Ф8) допускается.
  - JaCoCo: core-плагин, `toolVersion = "0.8.16"`; порог 75% LINE для `com/helpdesk/**/service/**`; `check` от JaCoCo не зависит; `jacocoTestCoverageVerification` зависит от `test` и `integrationTest` (без БД падает сообщением integrationTest); `jacocoTestReport` зависит только от `test` и подхватывает `integrationTest.exec`, если он есть.
  - Демо-данные: только профиль dev и `app.demo-data=true`; INSERT справочных строк - `ON CONFLICT DO NOTHING` без цели, заявки рассчитаны на свежую базу; пароль демо-учеток - только BCrypt-хеш в V1000 (раздел 6).
  - Прогон JMeter и отчет в `docs/` отложены до установки PostgreSQL и JMeter (`brew install jmeter` - только с согласия пользователя); в Ф9 создан только `load/helpdesk.jmx`.
  - Логирование и actuator без изменений кода (health, `LOG_LEVEL`, traceId, graceful shutdown уже есть); probes и Prometheus - Ф11/P2.
  - Отложено до установки PostgreSQL и JMeter: прогон `integrationTest`, проверка порога JaCoCo, прогон JMeter и отчет в `docs/`.

Ф10 (P2, по желанию): похожие заявки (`GET /api/tickets/{id}/similar` на `ts_rank` по search_vector среди RESOLVED/CLOSED), создание от имени заявителя, пауза SLA, импорт календаря, CSV-экспорт, CI.

Ф11. Развертывание (после Ф9; независимо от Ф10).
- Dockerfile backend, docker-compose (раздел 19), манифесты Kubernetes (отдельный план), Nginx TLS совместно с frontend, backup/restore, по желанию Testcontainers.
- Критерий: проверки раздела 20 и финальные проверки раздела 22, требующие Docker.

## 22. Проверки для скаутов

После каждой фазы (из `backend/`):
- `./gradlew clean check` - без БД (модульные тесты, ArchUnit, компиляция интеграционных тестов).
- `./gradlew integrationTest` - при доступном PostgreSQL и заданных `TEST_DB_*` (раздел 18.1); иначе отметить в CLAUDE.md, что не прогонялись.
- `./gradlew jacocoTestReport jacocoTestCoverageVerification` (с Ф3; требует прогона с БД).
- С БД, приложение запущено `./gradlew bootRun --args='--spring.profiles.active=dev'`:
  - `curl -s -X POST http://localhost:8080/api/auth/login -H 'Content-Type: application/json' -d '{"username":"admin","password":"Admin2026"}'` -> 200 с `accessToken` (с Ф1; после принудительной смены пароля - новым паролем; в базе, созданной уже с демо-данными (Ф9+), - `admin`/`Demo2026`).
  - `curl -s -o /dev/null -w '%{http_code}' http://localhost:8080/api/tickets` -> 401.
  - С токеном ANALYST: `GET /api/tickets` -> 403; с токеном OPERATOR: `GET /api/reports/summary?start=2026-06-01&end=2026-06-30` -> 403.
- Ф11 (Docker): `docker compose up -d --build && docker compose ps` - все сервисы healthy; `docker compose down && docker compose up -d` -> заявки и вложения на месте; `curl -I http://localhost` -> 301 на https; JMeter через https - критерии раздела 18.

## 23. Трассировка требований документа (самопроверка)

| Требование [Док] | Backend | Frontend | Статус |
|---|---|---|---|
| Портал, форма: тема, описание, категория, вложения [148] | 14.5, 12 | экран «Новая заявка» | покрыто |
| ID с датой и счетчиком, время, NEW, очередь, письмо с временем реакции [149] | 6 (number), 8, 11 | детали заявки | покрыто (#5) |
| 6 статусов, регламент переходов, журнал, бессрочное хранение [150] | 8, 6 (удаления заявок нет) | детали заявки | покрыто |
| Маршрутизация, исполнитель или группа, матрица приоритетов [151] | 9, 7, 6 | назначение, классификация | покрыто (#4, #6) |
| SLA: 2 норматива, рабочий календарь, отсчет, предупреждение, фиксация нарушения [152] | 10 | SLA-индикатор, админка | покрыто (#1, #2) |
| Уведомления по событиям, шаблоны с переменными, правка через веб [153] | 11, 14.10 | админка «Шаблоны» | покрыто |
| Дашборд: поступившие/закрытые, категории, приоритеты, среднее время по категориям и исполнителям, SLA, динамика, период, выгрузка [154]; разбивка по статусам [189-190] | 13, 14.8 | Аналитика, Отчеты | покрыто |
| Админ: учетки (создание, деактивация, сброс), роли, категории, группы, SLA, шаблоны, календарь, без перезапуска [155] | 14.10 | Администрирование | покрыто |
| НФТ производительность, надежность, безопасность, удобство, сопровождаемость, переносимость [157-162] | 20 | разделы НФТ frontend | покрыто |
| TO-BE: уточнение, возврат, решение, подтверждение/3 дня, возврат с комментарием, таймеры SLA, эскалация [166-170] | 8, 10, 11 | детали заявки | покрыто (#8-#13) |
| 5 ролей, их права [172-177, 182-184] | 7 | меню, guards, действия | покрыто |
| ADMIN: эскалация [176] | 8, 14.5 | действие «Эскалировать» | покрыто [Решение] |
| Оператор: закрытие по истечении срока ожидания ответа [183] | 3, 8 | действие «Закрыть без ответа» | покрыто составным действием [Решение] |
| Аналитик: сравнение периодов [184] | 13, 14.8 | Отчеты | покрыто |
| Портал: обязательные тема/описание, необязательные категория/приоритет; кабинет с фильтром [185-186] | 14.5 | мастер, список | покрыто |
| Маршрутизация после сохранения, уведомление оператору [187] | 9, 11 | - | покрыто |
| SLA в минутах на категории, 80%, флаг [188] | 10, 6 | - | покрыто |
| Аналитика только чтение, ECharts, Excel [189-190] | 13 | Аналитика | покрыто |
| SMTP, асинхронно, без отката [191] | 11 | - | покрыто |
| Админ только ADMIN, 403 [192] | 15 | RoleGuard | покрыто |
| ER: 6 сущностей и поля [193-197] | 6 | - | покрыто (+ доп. поля с [Решение]) |
| Flyway, именование, checksum [200] | 6 | - | покрыто |
| Компоненты: контроллеры, сервисы, репозитории, SecurityConfig [202] | 5 | - | покрыто |
| Развертывание: 3 контейнера, только внешний порт Nginx [205, рис.3] | 19 | сборка | покрыто (+443) |
| Эндпоинты и коды 401/403, Swagger [208] | 14, 15 | интеграция API | покрыто |
| Пакеты, паттерны (репозиторий, DTO, наблюдатель, стратегия) [211-213] | 5, 9, 11 | - | покрыто |
| JWT (sub, role, exp 24 ч, JWT_SECRET), фильтр, bcrypt [214-215] | 15 | interceptors | покрыто |
| createTicket, changeStatus, матрица, история, события, Specification по роли [216-218] | 8, 7 | - | покрыто |
| Алгоритм маршрутизации, порог [219-221] | 9 | - | покрыто |
| ReportService: REPEATABLE READ, кэш 1 ч, 5 запросов [224-230] | 13 | - | покрыто |
| Экспорт xlsx: листы, имя файла [239-240] | 13 | выгрузка Blob | покрыто |
| Docker: образы, nginx, compose, .env, переменные, процедуры [259-276] | 17, 19 | сборка | отложено до Ф11 |
| Тестирование: Spock, Testcontainers, GreenMail, JMeter, Postman, JaCoCo 75% [279-296] | 18 | - | покрыто (Spock - с оговоркой раздела 4; Testcontainers заменен локальной БД до Ф11, раздел 18.1) |
| Исправленные дефекты: гонка, отсчет SLA, 400 на sortBy, рекурсия, 401 на просроченный JWT [298-304] | 9, 10, 14.1, 16, 15 | - | покрыто |
| Jetty 250, Hikari 20 [311] | 17 | - | покрыто |
| Подсказки приоритета, адаптив 768 px, z-index [325-329] | - | мастер, адаптив, z-index токены | покрыто |
| Вложения в следующей версии [330, 406] | 12 | вложения | покрыто (реализуются) |
| ИИ-классификация, RAG [407-408] | 2 (вне объема) | - | вне объема по документу |

Самопроверка: каждая из 7 групп ФТ [Док 148-155], 6 конкретизированных НФТ [Док 157-162], 8 переходов [Док 217], 5 ролей, 6 сущностей ER, 9 эндпоинтов документа [Док 208] присутствуют в разделах выше; все противоречия из facts 20.1 (`reference/project_facts.md`: в пакет не входит и в проекте frontend не найден, для разработки не требуется), влияющие на реализацию (п. 1-17, 19-22, 30, 31, N1, N3, N8), имеют решение в разделе 3 или в профильном разделе; не влияющие на реализацию (18, 23-29, 32, N2, N4-N7, N9, N10) - вне плана.

## 24. Вопросы пользователю (подтвердить решения)

1. SLA: база в категории x коэффициент приоритета (по умолчанию 1,0) и счет в рабочих минутах; часы пилота («24 ч», «8 ч») трактуются как рабочие часы (раздел 3 #1, V11).
2. Рабочий график по умолчанию пн-пт 09:00-18:00 с перерывом 13:00-14:00, пояс Europe/Moscow.
3. Получатели SLA-эскалации - все ADMIN («руководитель ИТ») (#3).
4. Формат номера заявки `ГГГГММДД-NNNN` (#5).
5. Отмена заявителем своей заявки в статусе «Новая» (#11).
6. ADMIN видит внутренние комментарии и имеет доступ к аналитике (#31).
7. Хост: Linux или Windows Server 2019 (тогда Linux-ВМ) (#19); источник TLS-сертификата (#20).
8. Лимиты вложений: 10 МБ, 5 файлов, список расширений (раздел 12); нужен ли `dwg` и больший лимит для чертежей.
9. Порог `MAX_ASSIGNMENTS` по умолчанию 10.
10. RPO резервного копирования 24 ч (ежедневный дамп).
11. Пауза SLA в «Ожидании» не применяется (раздел 3), хотя статус описан как «приостановленная».
12. «Закрыть без ответа» тремя переходами через «В работе» и «Решена» (раздел 8): устраивает ли это, учитывая, что такая заявка учитывается в аналитике как закрытая и по SLA включает время ожидания; нужен ли фиксированный или автоматический срок ожидания.
13. Ручная эскалация администратором: достаточно ли причины, события и уведомления исполнителю и операторам (раздел 11).
