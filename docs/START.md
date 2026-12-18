# Старт backend

## 1. Расположение

В корне проекта `/Users/johnjohnes/FrontendProjects/bug_tracker_masters` рядом лежат `frontend/` и `backend/`. `backend/` - корень Gradle-проекта; пути и команды ниже даны относительно `backend/`.

## 2. Первая сессия

Открыть Claude Code в корне проекта или в папке `backend/` и отправить:

```
Начинаем backend системы Helpdesk в папке backend/. Прочитай backend/CLAUDE.md, backend/docs/plan_backend.md и backend/docs/contract-appendix.md. Frontend в frontend/ - только для чтения. Docker и PostgreSQL пока не используются (см. backend/CLAUDE.md, раздел «Ограничения сейчас»). Составь план фазы Ф0 (backend/docs/plan_backend.md, раздел 21) и выполни ее в backend/. В конце прогони ./gradlew check из backend/ и обнови «Статус фаз» в backend/CLAUDE.md. Git-команды не выполняй.
```

## 3. PostgreSQL (позже, вручную)

```
brew install postgresql@17
brew services start postgresql@17
```

Добавить бинарные файлы в PATH (путь показывает `brew info postgresql@17`; обычно `/opt/homebrew/opt/postgresql@17/bin`).

Целевая версия - 17; PostgreSQL 18.7 тоже работает (проверено 06.12.2026): вместо `postgresql@17` можно использовать `postgresql@18`.

```
createuser -P helpdesk          # пароль helpdesk, только локально
createdb -O helpdesk -T template0 -E UTF8 --locale=ru_RU.UTF-8 helpdesk
createdb -O helpdesk -T template0 -E UTF8 --locale=ru_RU.UTF-8 helpdesk_test
psql -d helpdesk -c "SELECT lower('ЛИЦЕНЗИИ')"    # ожидается: лицензии
psql -d postgres -Atc "SELECT datname, datcollate, datctype FROM pg_database"
```

В выводе последней команды у баз `helpdesk` и `helpdesk_test` оба значения (`datcollate`, `datctype`) должны быть `ru_RU.UTF-8`.

Локаль обязательна: Homebrew может инициализировать кластер с локалью C (для `postgresql@17` не подтверждено), при которой PostgreSQL не переводит кириллицу в нижний регистр (уникальность имен категорий и групп, поиск). Независимо от этого базы создаются с `ru_RU.UTF-8` (команды выше).

Интеграционные тесты:

```
export TEST_DB_URL=jdbc:postgresql://localhost:5432/helpdesk_test
./gradlew integrationTest
```

Порог покрытия (75% строк сервисного слоя):

```
./gradlew integrationTest jacocoTestCoverageVerification
```

Нагрузочный тест: `brew install jmeter` (только с согласия пользователя), запуск и критерии - `README.md`, раздел «Нагрузочный тест».

Postman: импортировать `docs/postman/helpdesk.postman_collection.json` (см. `README.md`, раздел «Postman»).

Запуск приложения: `./gradlew bootRun --args='--spring.profiles.active=dev'`.
Администратор: `admin` / `Admin2026` (при первом входе требуется смена пароля; только при `APP_DEMO_DATA=false` - в профиле dev демо-данные включены по умолчанию). В базе, созданной уже с демо-данными (после Ф9, профиль dev), - `admin` / `Demo2026` и демо-учетки из `../frontend/src/mocks/seed/users.ts`.

## 4. Почта (необязательно)

`brew install mailpit`, запустить `mailpit`, интерфейс - http://localhost:8025. Переменные - как в разделе 17 плана: `MAIL_ENABLED=true MAIL_HOST=localhost MAIL_PORT=1025 MAIL_SMTP_STARTTLS=false` (при `MAIL_SMTP_STARTTLS=true` STARTTLS обязателен, а Mailpit по умолчанию его не предлагает).

## 5. Связка с frontend

Если запущен мок-сервер (`npm run start:mock`) на порту 4200, сначала остановить его. Затем из `backend/`:

```
cd ../frontend && npm start
```

`npm start` проксирует `/api` на localhost:8080 (`../frontend/proxy.conf.json`).

## 6. Дальше

После Ф9 - этап Ф11 (Docker, Kubernetes; раздел 19 плана).
