# Helpdesk: backend

Серверная часть системы Helpdesk. План - `docs/plan_backend.md`.

## Требования

- JDK 21.
- Глобальный Gradle не нужен: сборка через `./gradlew`.
- PostgreSQL 17 (проверено и на 18.7) - только для интеграционных тестов и запуска приложения (настройка: `docs/START.md`).

## Команды

```sh
# сборка, модульные тесты и ArchUnit, без БД
./gradlew check

# отчет покрытия, без БД: build/reports/jacoco/test/html/index.html
./gradlew test jacocoTestReport

# порог 75% строк классов ..service.., только с БД
TEST_DB_URL=jdbc:postgresql://localhost:5432/helpdesk_test ./gradlew integrationTest jacocoTestCoverageVerification

# интеграционные тесты, нужен PostgreSQL
TEST_DB_URL=jdbc:postgresql://localhost:5432/helpdesk_test ./gradlew integrationTest
# Имя тестовой базы должно оканчиваться на `_test`: перед тестами схема очищается.

# запуск с профилем dev, нужен PostgreSQL
./gradlew bootRun --args='--spring.profiles.active=dev'
```

## Версии

| Компонент | Версия |
|---|---|
| Spring Boot | 4.2.0 |
| Gradle (wrapper) | 9.9.3 |
| springdoc-openapi-starter-webmvc-ui | 3.2.1 |
| Spock (`spock-core`) | 2.4-groovy-5.0 |
| Groovy | 5.1.3 |
| JUnit | 6.1.3 |
| Spring Security | из Spring Boot |
| jjwt | 0.12.6 |
| ArchUnit | 1.5.1 |
| JaCoCo | 0.8.16 |

## Тестовый стек

Модульные тесты - Spock без Spring-контекста и БД (`src/test/groovy`); интеграционные - JUnit (`src/integrationTest/java`). Срезы `@WebMvcTest` - на JUnit (`src/test/java`), без БД, входят в `check`.

Итог spike Ф0:

- S1: Spock 2.4-groovy-5.0 запускается на JUnit 6.1.3 с Groovy 5.1.3; запасной вариант не понадобился.
- S2: spock-spring 2.4-groovy-5.0 работает с Boot 4.2 (контекст без БД). Зависимость и проверочный спек удалены: тесты со Spring-контекстом пишутся на JUnit.
- S3: `RestTestClient` - координаты `spring-boot-resttestclient` и `spring-boot-starter-webmvc-test` подтверждены компиляцией; работа во время выполнения подтверждена прогоном `integrationTest` на PostgreSQL 18.7.

## Переменные окружения

Перечень - `.env.example`. Значения по умолчанию - профиля `default`; профиль `dev` задает свои (`src/main/resources/application-dev.yml`).

| Имя | По умолчанию | Назначение |
|---|---|---|
| `DB_URL` | нет (обязательна) | JDBC-адрес базы |
| `DB_USERNAME` | нет (обязательна) | пользователь базы |
| `DB_PASSWORD` | нет (обязательна) | пароль базы |
| `POSTGRES_DB` | `helpdesk` в `.env.example` | база контейнера PostgreSQL (Ф11) |
| `POSTGRES_USER` | `helpdesk` в `.env.example` | пользователь контейнера PostgreSQL (Ф11) |
| `POSTGRES_PASSWORD` | задать свое | пароль контейнера PostgreSQL (Ф11) |
| `JWT_SECRET` | нет (обязательна) | ключ подписи JWT, не короче 32 байт |
| `JWT_EXPIRATION` | `86400000` | срок действия токена, мс |
| `MAIL_ENABLED` | `true` | отправка писем |
| `MAIL_HOST` | `localhost` | SMTP-сервер |
| `MAIL_PORT` | `25` | SMTP-порт |
| `MAIL_USERNAME` | пусто | пользователь SMTP |
| `MAIL_PASSWORD` | пусто | пароль SMTP |
| `MAIL_FROM` | `noreply@helpdesk.local` | адрес отправителя |
| `MAIL_SMTP_STARTTLS` | `true` | STARTTLS; при `true` он обязателен, без него письмо не отправляется |
| `APP_BASE_URL` | нет (обязательна) | адрес приложения для ссылок в письмах |
| `APP_TIMEZONE` | `Europe/Moscow` | часовой пояс бизнес-правил |
| `ADMIN_USERNAME` | пусто | начальный администратор (нужен, если активного администратора нет) |
| `ADMIN_PASSWORD` | пусто | пароль начального администратора |
| `ADMIN_EMAIL` | пусто | e-mail начального администратора |
| `MAX_ASSIGNMENTS` | `10` | максимальное число назначений |
| `SLA_CHECK_INTERVAL` | `60s` | интервал проверки SLA |
| `ATTACHMENTS_DIR` | `./data/attachments` | каталог вложений |
| `ATTACHMENT_MAX_SIZE_MB` | `10` | максимальный размер файла, МБ |
| `ATTACHMENT_ALLOWED_EXTENSIONS` | `png,jpg,jpeg,gif,webp,pdf,txt,log,csv,zip,7z,docx,xlsx,dwg` | разрешенные расширения |
| `SWAGGER_ENABLED` | `false` | Swagger UI и описание API |
| `APP_DEMO_DATA` | `false` | демо-данные (только профиль dev) |
| `LOG_LEVEL` | `INFO` | уровень логирования `com.helpdesk` |

В профиле `default` backend доверяет заголовкам `X-Forwarded-*` (`server.forward-headers-strategy=native`), поэтому должен быть доступен только через Nginx: при прямом доступе IP клиента в журнале безопасности можно подделать. В профиле `dev` заголовки не учитываются.

## Демо-данные

Подключаются только в профиле dev при `APP_DEMO_DATA=true` (в dev включено по умолчанию), скрипт - `src/main/resources/db/demo/V1000__demo_data.sql`. Нужна свежая база. Базу с примененными демо-данными нужно пересоздать перед применением любой новой миграции схемы.

Учетки совпадают с `../frontend/src/mocks/seed/users.ts`, пароль у всех `Demo2026`: `admin` (ADMIN), `operator` (OPERATOR), `exec.net`, `exec.ws`, `exec.sw` (EXECUTOR), `analyst` (ANALYST), `user`, `user2` (REQUESTER), `newbie` (требуется смена пароля), `blocked` (неактивен).

## Нагрузочный тест

Нужны JMeter и запущенное приложение. Тест изменяет данные, поэтому запускать его на отдельной (или пересоздаваемой) базе:

```sh
jmeter -n -t load/helpdesk.jmx -Jpassword=... -l build/jmeter/results.jtl -e -o build/jmeter/report
```

Свойства: `-Jhost` (`localhost`), `-Jport` (`8080`), `-Jprotocol` (`http`), `-Jusers` (30), `-Jrampup` (30), `-Jduration` (300, с), `-Jusername` (`admin` - демо-учетка ADMIN без обязательной смены пароля). В базе без демо-данных у `admin` сначала нужно сменить временный пароль. Каждый поток добавляет внутренние комментарии, писем они не создают.

Критерии (раздел 18 плана): при 30 пользователях: p95 стандартных операций <= 2 с, ошибок 0%; пропускная способность >= 100 req/s — на профиле `-Jusers=300` (таймер 1-3 с перед каждым запросом ограничивает поток ~N/(2 с + время ответа), при 30 пользователях ~15 req/s). Профили 50/150/300 - через `-Jusers`.

## Postman

Импортировать `docs/postman/helpdesk.postman_collection.json`, задать переменные коллекции `username` и `password`, выполнить `Auth / Login` - токен сохранится в переменную `token`.
