-- Демо-данные, только профиль dev. Учетки, группы и подкатегории - из seed мок-бэкенда.
-- Заявки, история и комментарии рассчитаны на свежую базу.

INSERT INTO users (username, password_hash, full_name, email, role, is_active, must_change_password, created_at, updated_at) VALUES
    ('admin', '$2y$10$KQhbFBw8y2mQ5.Ggxz1BqOCivmthdrCOcYNQRT0z0gsnVqYELL/ba', 'Андрей Смирнов', 'admin@example.com', 'ADMIN'::user_role, true, false, '2026-01-12 06:00:00+00', '2026-01-12 06:00:00+00'),
    ('operator', '$2y$10$KQhbFBw8y2mQ5.Ggxz1BqOCivmthdrCOcYNQRT0z0gsnVqYELL/ba', 'Ольга Кузнецова', 'operator@example.com', 'OPERATOR'::user_role, true, false, '2026-01-12 06:00:00+00', '2026-01-12 06:00:00+00'),
    ('exec.net', '$2y$10$KQhbFBw8y2mQ5.Ggxz1BqOCivmthdrCOcYNQRT0z0gsnVqYELL/ba', 'Дмитрий Волков', 'exec.net@example.com', 'EXECUTOR'::user_role, true, false, '2026-01-12 06:00:00+00', '2026-01-12 06:00:00+00'),
    ('exec.ws', '$2y$10$KQhbFBw8y2mQ5.Ggxz1BqOCivmthdrCOcYNQRT0z0gsnVqYELL/ba', 'Сергей Морозов', 'exec.ws@example.com', 'EXECUTOR'::user_role, true, false, '2026-01-12 06:00:00+00', '2026-01-12 06:00:00+00'),
    ('exec.sw', '$2y$10$KQhbFBw8y2mQ5.Ggxz1BqOCivmthdrCOcYNQRT0z0gsnVqYELL/ba', 'Елена Павлова', 'exec.sw@example.com', 'EXECUTOR'::user_role, true, false, '2026-01-12 06:00:00+00', '2026-01-12 06:00:00+00'),
    ('analyst', '$2y$10$KQhbFBw8y2mQ5.Ggxz1BqOCivmthdrCOcYNQRT0z0gsnVqYELL/ba', 'Наталья Соколова', 'analyst@example.com', 'ANALYST'::user_role, true, false, '2026-01-12 06:00:00+00', '2026-01-12 06:00:00+00'),
    ('user', '$2y$10$KQhbFBw8y2mQ5.Ggxz1BqOCivmthdrCOcYNQRT0z0gsnVqYELL/ba', 'Иван Петров', 'user@example.com', 'REQUESTER'::user_role, true, false, '2026-01-12 06:00:00+00', '2026-01-12 06:00:00+00'),
    ('user2', '$2y$10$KQhbFBw8y2mQ5.Ggxz1BqOCivmthdrCOcYNQRT0z0gsnVqYELL/ba', 'Мария Орлова', 'user2@example.com', 'REQUESTER'::user_role, true, false, '2026-01-12 06:00:00+00', '2026-01-12 06:00:00+00'),
    ('newbie', '$2y$10$KQhbFBw8y2mQ5.Ggxz1BqOCivmthdrCOcYNQRT0z0gsnVqYELL/ba', 'Павел Зайцев', 'newbie@example.com', 'REQUESTER'::user_role, true, true, '2026-01-12 06:00:00+00', '2026-01-12 06:00:00+00'),
    ('blocked', '$2y$10$KQhbFBw8y2mQ5.Ggxz1BqOCivmthdrCOcYNQRT0z0gsnVqYELL/ba', 'Олег Лебедев', 'blocked@example.com', 'REQUESTER'::user_role, false, false, '2026-01-12 06:00:00+00', '2026-01-12 06:00:00+00')
ON CONFLICT DO NOTHING;

INSERT INTO executor_group (name) VALUES
    ('Сеть'),
    ('Рабочие станции'),
    ('Лицензионное ПО')
ON CONFLICT DO NOTHING;

-- Корневые категории созданы V11. Подкатегория без корня в V11 пропускается (JOIN по родителю)
INSERT INTO category (name, parent_id, default_priority)
SELECT d.name, p.id, d.default_priority::ticket_priority
FROM (VALUES
    ('Программные сбои (AutoCAD, Autodesk Revit, ЛИРА-САПР, 1С)', 'AutoCAD', NULL),
    ('Программные сбои (AutoCAD, Autodesk Revit, ЛИРА-САПР, 1С)', 'Autodesk Revit', NULL),
    ('Программные сбои (AutoCAD, Autodesk Revit, ЛИРА-САПР, 1С)', 'ЛИРА-САПР', NULL),
    ('Программные сбои (AutoCAD, Autodesk Revit, ЛИРА-САПР, 1С)', '1С', 'HIGH'),
    ('Рабочая станция и периферия', 'Принтеры и плоттеры', NULL)
) AS d(parent_name, name, default_priority)
JOIN category p ON p.parent_id IS NULL AND lower(p.name) = lower(d.parent_name)
ON CONFLICT DO NOTHING;

INSERT INTO user_group (user_id, group_id)
SELECT u.id, g.id
FROM (VALUES
    ('exec.net', 'Сеть'),
    ('exec.ws', 'Рабочие станции'),
    ('exec.sw', 'Лицензионное ПО')
) AS d(username, group_name)
JOIN users u ON lower(u.username) = lower(d.username)
JOIN executor_group g ON lower(g.name) = lower(d.group_name)
ON CONFLICT DO NOTHING;

INSERT INTO category_group (category_id, group_id)
SELECT c.id, g.id
FROM (VALUES
    ('Сетевые инциденты и удаленный доступ', 'Сеть'),
    ('Рабочая станция и периферия', 'Рабочие станции'),
    ('Программные сбои (AutoCAD, Autodesk Revit, ЛИРА-САПР, 1С)', 'Лицензионное ПО')
) AS d(category_name, group_name)
JOIN category c ON c.parent_id IS NULL AND lower(c.name) = lower(d.category_name)
JOIN executor_group g ON lower(g.name) = lower(d.group_name)
ON CONFLICT DO NOTHING;

-- По одной заявке на день (от 1 до 30 дней назад), номер - первый за свой день
INSERT INTO ticket (number, title, description, status, priority, requester_id, assignee_id, assigned_group_id, category_id,
    resolution, created_at, updated_at, first_response_at, resolved_at, closed_at, auto_close_at,
    response_due_at, response_warning_at, resolution_due_at, resolution_warning_at, resolution_warned_at, resolution_breached_at,
    rating, rated_at)
SELECT
    to_char((s.created_at AT TIME ZONE 'Europe/Moscow')::date, 'YYYYMMDD') || '-0001',
    s.title,
    s.description,
    s.status::ticket_status,
    s.priority::ticket_priority,
    (SELECT u.id FROM users u WHERE lower(u.username) = lower(s.requester)),
    (SELECT u.id FROM users u WHERE lower(u.username) = lower(s.assignee)),
    (SELECT g.id FROM executor_group g WHERE lower(g.name) = lower(s.grp)),
    (SELECT c.id FROM category c WHERE lower(c.name) = lower(s.category)),
    s.resolution,
    s.created_at,
    CASE s.status
        WHEN 'NEW' THEN s.created_at
        WHEN 'IN_PROGRESS' THEN s.created_at + interval '30 minutes'
        WHEN 'RESOLVED' THEN now() - interval '2 hours'
        WHEN 'CLOSED' THEN s.created_at + interval '2 days' + CASE WHEN s.rating IS NULL THEN interval '0' ELSE interval '1 hour' END
        ELSE s.created_at + interval '1 hour'
    END,
    CASE WHEN s.status <> 'NEW' THEN s.created_at + interval '30 minutes' END,
    CASE s.status
        WHEN 'RESOLVED' THEN now() - interval '2 hours'
        WHEN 'CLOSED' THEN s.created_at + interval '1 day'
    END,
    CASE WHEN s.status = 'CLOSED' THEN s.created_at + interval '2 days' END,
    CASE WHEN s.status = 'RESOLVED' THEN now() + interval '2 days' END,
    s.created_at + interval '8 hours',
    s.created_at + interval '8 hours' * 0.8,
    s.created_at + interval '72 hours',
    s.created_at + interval '72 hours' * 0.8,
    CASE WHEN s.status = 'RESOLVED' THEN s.created_at + interval '72 hours' * 0.8 END,
    CASE WHEN s.status = 'RESOLVED' THEN s.created_at + interval '72 hours' END,
    s.rating,
    CASE WHEN s.rating IS NOT NULL THEN s.created_at + interval '2 days' + interval '1 hour' END
FROM (
    SELECT d.*, date_trunc('minute', now()) - d.day_offset * interval '24 hours' AS created_at
    FROM (VALUES
        (1, 'Нужен доступ к общей папке проекта', 'Прошу открыть доступ на чтение и запись к папке нового проекта.', 'NEW', 'MEDIUM', 'user', NULL, NULL, NULL, NULL, NULL),
        (2, 'Не работает кофемашина в переговорной', 'Непонятно, к кому обратиться: кофемашина не включается.', 'NEW', 'LOW', 'user2', NULL, NULL, NULL, NULL, NULL),
        (3, 'Не открывается чертеж AutoCAD', 'При открытии файла чертежа появляется сообщение о повреждении.', 'NEW', 'MEDIUM', 'user', 'exec.sw', 'Лицензионное ПО', 'AutoCAD', NULL, NULL),
        (4, 'Плоттер печатает с полосами', 'На распечатках формата A1 появились вертикальные полосы.', 'NEW', 'MEDIUM', 'user2', 'exec.ws', 'Рабочие станции', 'Принтеры и плоттеры', NULL, NULL),
        (5, 'Пропадает сеть в кабинете 214', 'Несколько раз в час пропадает подключение к локальной сети.', 'NEW', 'HIGH', 'user', 'exec.net', 'Сеть', 'Сетевые инциденты и удаленный доступ', NULL, NULL),
        (6, 'Мерцает монитор на рабочем месте', 'Монитор мерцает и иногда гаснет на несколько секунд.', 'NEW', 'LOW', 'user2', 'exec.ws', 'Рабочие станции', 'Рабочая станция и периферия', NULL, NULL),
        (7, 'Не проводится документ в 1С', 'При проведении накладной 1С выдает ошибку блокировки.', 'IN_PROGRESS', 'HIGH', 'user', 'exec.sw', 'Лицензионное ПО', '1С', NULL, NULL),
        (8, 'Revit аварийно закрывается при синхронизации', 'При синхронизации с файлом хранилища программа закрывается.', 'IN_PROGRESS', 'HIGH', 'user2', 'exec.sw', 'Лицензионное ПО', 'Autodesk Revit', NULL, NULL),
        (9, 'Не подключается VPN из дома', 'Клиент VPN зависает на этапе проверки учетных данных.', 'IN_PROGRESS', 'HIGH', 'user', 'exec.net', 'Сеть', 'Сетевые инциденты и удаленный доступ', NULL, NULL),
        (10, 'Компьютер долго загружается', 'Загрузка системы занимает больше десяти минут.', 'IN_PROGRESS', 'MEDIUM', 'user2', 'exec.ws', 'Рабочие станции', 'Рабочая станция и периферия', NULL, NULL),
        (11, 'ЛИРА-САПР не видит ключ защиты', 'После перезагрузки расчетный комплекс запускается в демо-режиме.', 'IN_PROGRESS', 'CRITICAL', 'user', 'exec.sw', 'Лицензионное ПО', 'ЛИРА-САПР', NULL, NULL),
        (12, 'Принтер в бухгалтерии не берет бумагу', 'Принтер сообщает о пустом лотке, хотя бумага загружена.', 'IN_PROGRESS', 'MEDIUM', 'user2', 'exec.ws', 'Рабочие станции', 'Принтеры и плоттеры', NULL, NULL),
        (13, 'Низкая скорость доступа к файловому серверу', 'Файлы с сервера открываются заметно дольше обычного.', 'IN_PROGRESS', 'MEDIUM', 'user', 'exec.net', 'Сеть', 'Сетевые инциденты и удаленный доступ', NULL, NULL),
        (14, 'Нужна установка AutoCAD на новый компьютер', 'Новому сотруднику требуется AutoCAD на рабочем месте.', 'IN_PROGRESS', 'LOW', 'user2', 'exec.sw', 'Лицензионное ПО', 'AutoCAD', NULL, NULL),
        (15, 'Не печатает сетевой принтер', 'Задания остаются в очереди печати и не выполняются.', 'AWAITING_REQUESTER', 'MEDIUM', 'user', 'exec.ws', 'Рабочие станции', 'Принтеры и плоттеры', NULL, NULL),
        (16, 'Ошибка лицензии Revit', 'При запуске Revit сообщает, что лицензия недоступна.', 'AWAITING_REQUESTER', 'HIGH', 'user2', 'exec.sw', 'Лицензионное ПО', 'Autodesk Revit', NULL, NULL),
        (17, 'Нет Wi-Fi в переговорной', 'Ноутбуки не находят беспроводную сеть в переговорной.', 'AWAITING_REQUESTER', 'MEDIUM', 'user', 'exec.net', 'Сеть', 'Сетевые инциденты и удаленный доступ', NULL, NULL),
        (18, 'Не работает клавиатура', 'Часть клавиш перестала реагировать на нажатия.', 'RESOLVED', 'LOW', 'user2', 'exec.ws', 'Рабочие станции', 'Рабочая станция и периферия', 'Клавиатура заменена.', NULL),
        (19, 'Отчет в 1С формируется с ошибкой', 'Оборотно-сальдовая ведомость не формируется за прошлый квартал.', 'RESOLVED', 'HIGH', 'user', 'exec.sw', 'Лицензионное ПО', '1С', 'Исправлены настройки отчета.', NULL),
        (20, 'Не открывается внутренний портал', 'Браузер сообщает, что сайт портала недоступен.', 'RESOLVED', 'MEDIUM', 'user2', 'exec.net', 'Сеть', 'Сетевые инциденты и удаленный доступ', 'Исправлена запись DNS.', NULL),
        (21, 'Шумит системный блок', 'Вентилятор системного блока работает очень громко.', 'RESOLVED', 'LOW', 'user', 'exec.ws', 'Рабочие станции', 'Рабочая станция и периферия', 'Выполнена чистка и заменен вентилятор.', NULL),
        (22, 'AutoCAD зависает при сохранении', 'Сохранение крупного чертежа приводит к зависанию программы.', 'CLOSED', 'MEDIUM', 'user2', 'exec.sw', 'Лицензионное ПО', 'AutoCAD', 'Установлено обновление программы.', 5),
        (23, 'Замятие бумаги в плоттере', 'Плоттер замял рулон и не продолжает печать.', 'CLOSED', 'MEDIUM', 'user', 'exec.ws', 'Рабочие станции', 'Принтеры и плоттеры', 'Удален застрявший лист, проверена подача.', 4),
        (24, 'Обрывается удаленный рабочий стол', 'Сеанс удаленного рабочего стола обрывается каждые несколько минут.', 'CLOSED', 'HIGH', 'user2', 'exec.net', 'Сеть', 'Сетевые инциденты и удаленный доступ', 'Изменены параметры шлюза.', 5),
        (25, 'Обновление конфигурации 1С', 'Требуется обновить конфигурацию учетной базы.', 'CLOSED', 'HIGH', 'user', 'exec.sw', 'Лицензионное ПО', '1С', 'Конфигурация обновлена.', 4),
        (26, 'Подключение второго монитора', 'Прошу подключить и настроить второй монитор.', 'CLOSED', 'LOW', 'user2', 'exec.ws', 'Рабочие станции', 'Рабочая станция и периферия', 'Монитор подключен и настроен.', NULL),
        (27, 'Настройка сетевой розетки', 'Не работает сетевая розетка у нового рабочего места.', 'CLOSED', 'MEDIUM', 'user', 'exec.net', 'Сеть', 'Сетевые инциденты и удаленный доступ', 'Порт коммутатора включен.', NULL),
        (28, 'Шрифты в Revit отображаются неверно', 'В семействах вместо подписей отображаются посторонние символы.', 'CLOSED', 'LOW', 'user2', 'exec.sw', 'Лицензионное ПО', 'Autodesk Revit', 'Установлены недостающие шрифты.', NULL),
        (29, 'Заказ новой мыши', 'Прошу выдать новую мышь взамен старой.', 'CANCELLED', 'LOW', 'user', NULL, NULL, 'Прочие обращения', NULL, NULL),
        (30, 'Повторный запрос на смену учетной записи', 'Прошу переименовать учетную запись сотрудника.', 'CANCELLED', 'LOW', 'user2', NULL, NULL, 'Управление доступом и учетными записями', NULL, NULL)
    ) AS d(day_offset, title, description, status, priority, requester, assignee, grp, category, resolution, rating)
) AS s;

INSERT INTO ticket_number_counter (day, last_value)
SELECT DISTINCT (t.created_at AT TIME ZONE 'Europe/Moscow')::date, 1
FROM ticket t
ON CONFLICT DO NOTHING;

INSERT INTO ticket_status_history (ticket_id, changed_by, from_status, to_status, changed_at)
SELECT t.id, t.assignee_id, 'NEW'::ticket_status, 'IN_PROGRESS'::ticket_status, t.created_at + interval '30 minutes'
FROM ticket t
WHERE t.status IN ('IN_PROGRESS'::ticket_status, 'AWAITING_REQUESTER'::ticket_status, 'RESOLVED'::ticket_status, 'CLOSED'::ticket_status);

INSERT INTO ticket_status_history (ticket_id, changed_by, from_status, to_status, changed_at)
SELECT t.id, t.assignee_id, 'IN_PROGRESS'::ticket_status, 'AWAITING_REQUESTER'::ticket_status, t.created_at + interval '1 hour'
FROM ticket t
WHERE t.status IN ('AWAITING_REQUESTER'::ticket_status);

INSERT INTO ticket_status_history (ticket_id, changed_by, from_status, to_status, changed_at)
SELECT t.id, t.assignee_id, 'IN_PROGRESS'::ticket_status, 'RESOLVED'::ticket_status, t.resolved_at
FROM ticket t
WHERE t.status IN ('RESOLVED'::ticket_status, 'CLOSED'::ticket_status);

INSERT INTO ticket_status_history (ticket_id, changed_by, from_status, to_status, changed_at)
SELECT t.id, t.requester_id, 'RESOLVED'::ticket_status, 'CLOSED'::ticket_status, t.closed_at
FROM ticket t
WHERE t.status IN ('CLOSED'::ticket_status);

INSERT INTO ticket_status_history (ticket_id, changed_by, from_status, to_status, changed_at)
SELECT t.id, (SELECT u.id FROM users u WHERE lower(u.username) = 'operator'), 'NEW'::ticket_status, 'CANCELLED'::ticket_status, t.created_at + interval '1 hour'
FROM ticket t
WHERE t.status IN ('CANCELLED'::ticket_status);

INSERT INTO comment (ticket_id, author_id, body, is_internal, created_at)
SELECT t.id, t.assignee_id, 'Уточните, пожалуйста, когда проблема проявилась впервые и какое сообщение выводится на экран.', false, t.created_at + interval '1 hour'
FROM ticket t
WHERE t.status = 'AWAITING_REQUESTER'::ticket_status;

INSERT INTO comment (ticket_id, author_id, body, is_internal, created_at)
SELECT t.id, (SELECT u.id FROM users u WHERE lower(u.username) = 'operator'), 'Заявка отменена: обращение не требует работ ИТ-отдела.', false, t.created_at + interval '1 hour'
FROM ticket t
WHERE t.status = 'CANCELLED'::ticket_status;

INSERT INTO comment (ticket_id, author_id, body, is_internal, created_at)
SELECT t.id, t.assignee_id, d.body, true, t.created_at + interval '30 minutes'
FROM (VALUES
    ('Не проводится документ в 1С', 'Проверяю журнал регистрации и список активных сеансов.'),
    ('Не подключается VPN из дома', 'В журнале шлюза есть отказы по этой учетной записи.'),
    ('ЛИРА-САПР не видит ключ защиты', 'Нужно проверить службу сервера лицензий.')
) AS d(title, body)
JOIN ticket t ON t.title = d.title;

INSERT INTO comment (ticket_id, author_id, body, is_internal, created_at)
SELECT t.id, t.requester_id, d.body, false, t.created_at + interval '30 minutes'
FROM (VALUES
    ('Revit аварийно закрывается при синхронизации', 'Проблема повторяется у всей проектной группы.'),
    ('Компьютер долго загружается', 'Сегодня загрузка снова заняла около пятнадцати минут.'),
    ('Принтер в бухгалтерии не берет бумагу', 'Перезагрузка принтера не помогла.')
) AS d(title, body)
JOIN ticket t ON t.title = d.title;
