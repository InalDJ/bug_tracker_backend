INSERT INTO app_setting (key, value) VALUES
    ('sla.warning_threshold_percent', '80'),
    ('sla.default_response_minutes', '1440'),
    ('sla.default_resolution_minutes', '2400'),
    ('sla.priority_factor.LOW', '1.0'),
    ('sla.priority_factor.MEDIUM', '1.0'),
    ('sla.priority_factor.HIGH', '1.0'),
    ('sla.priority_factor.CRITICAL', '1.0'),
    ('ticket.auto_close_working_days', '3');

INSERT INTO priority_matrix (impact, urgency, priority) VALUES
    ('HIGH', 'HIGH', 'CRITICAL'), ('HIGH', 'MEDIUM', 'HIGH'), ('HIGH', 'LOW', 'MEDIUM'),
    ('MEDIUM', 'HIGH', 'HIGH'), ('MEDIUM', 'MEDIUM', 'MEDIUM'), ('MEDIUM', 'LOW', 'LOW'),
    ('LOW', 'HIGH', 'MEDIUM'), ('LOW', 'MEDIUM', 'LOW'), ('LOW', 'LOW', 'LOW');

INSERT INTO work_schedule (day_of_week, is_working, start_time, end_time, break_start, break_end) VALUES
    (1, true, '09:00', '18:00', '13:00', '14:00'),
    (2, true, '09:00', '18:00', '13:00', '14:00'),
    (3, true, '09:00', '18:00', '13:00', '14:00'),
    (4, true, '09:00', '18:00', '13:00', '14:00'),
    (5, true, '09:00', '18:00', '13:00', '14:00'),
    (6, false, NULL, NULL, NULL, NULL),
    (7, false, NULL, NULL, NULL, NULL);

INSERT INTO notification_template (code, name, subject, body) VALUES ('TICKET_CREATED_REQUESTER', 'Заявка создана (заявителю)', 'Заявка {{ticketNumber}} зарегистрирована', E'Здравствуйте, {{recipientName}}!\n\nВаша заявка {{ticketNumber}} «{{title}}» зарегистрирована {{createdAt}}.\nКатегория: {{category}}. Приоритет: {{priority}}.\nСрок первой реакции: {{responseDueAt}}. Срок решения: {{resolutionDueAt}}.\n\nСледить за заявкой: {{ticketUrl}}');

INSERT INTO notification_template (code, name, subject, body) VALUES ('TICKET_CREATED_OPERATOR', 'Новая заявка (операторам)', 'Новая заявка {{ticketNumber}}: {{title}}', E'Поступила заявка {{ticketNumber}} «{{title}}» от {{requesterName}} ({{createdAt}}).\nКатегория: {{category}}. Приоритет: {{priority}}.\nМаршрутизация: {{routingResult}}.\n\nОткрыть заявку: {{ticketUrl}}');

INSERT INTO notification_template (code, name, subject, body) VALUES ('TICKET_ASSIGNED_EXECUTOR', 'Назначение исполнителя', 'Вам назначена заявка {{ticketNumber}}', E'Здравствуйте, {{recipientName}}!\n\nЗаявка {{ticketNumber}} «{{title}}» назначена: исполнитель {{assigneeName}}, группа {{groupName}}.\nЗаявитель: {{requesterName}}. Приоритет: {{priority}}.\nСрок первой реакции: {{responseDueAt}}. Срок решения: {{resolutionDueAt}}.\n\nОткрыть заявку: {{ticketUrl}}');

INSERT INTO notification_template (code, name, subject, body) VALUES ('TICKET_STATUS_CHANGED_REQUESTER', 'Изменение статуса (заявителю)', 'Заявка {{ticketNumber}}: статус «{{status}}»', E'Здравствуйте, {{recipientName}}!\n\nСтатус заявки {{ticketNumber}} «{{title}}» изменен: {{status}}.\n{{comment}}\n\nПодробности: {{ticketUrl}}');

INSERT INTO notification_template (code, name, subject, body) VALUES ('TICKET_RESOLVED_REQUESTER', 'Заявка решена (заявителю)', 'Заявка {{ticketNumber}} решена: подтвердите решение', E'Здравствуйте, {{recipientName}}!\n\nПо заявке {{ticketNumber}} «{{title}}» выполнено решение:\n{{resolution}}\n\nПодтвердите решение или сообщите, что проблема не решена: {{ticketUrl}}\nБез ответа заявка закроется автоматически.');

INSERT INTO notification_template (code, name, subject, body) VALUES ('TICKET_CLOSED_REQUESTER', 'Заявка закрыта (заявителю)', 'Заявка {{ticketNumber}} закрыта', E'Здравствуйте, {{recipientName}}!\n\nЗаявка {{ticketNumber}} «{{title}}» закрыта.\nРешение: {{resolution}}\n\nОцените, пожалуйста, качество решения: {{ticketUrl}}');

INSERT INTO notification_template (code, name, subject, body) VALUES ('TICKET_COMMENT_REQUESTER', 'Комментарий сотрудника (заявителю)', 'Новый комментарий к заявке {{ticketNumber}}', E'Здравствуйте, {{recipientName}}!\n\nК заявке {{ticketNumber}} «{{title}}» добавлен комментарий:\n{{comment}}\n\nОтветить: {{ticketUrl}}');

INSERT INTO notification_template (code, name, subject, body) VALUES ('TICKET_COMMENT_STAFF', 'Комментарий заявителя (сотрудникам)', 'Заявитель ответил по заявке {{ticketNumber}}', E'{{requesterName}} добавил(а) комментарий к заявке {{ticketNumber}} «{{title}}»:\n{{comment}}\n\nОткрыть заявку: {{ticketUrl}}');

INSERT INTO notification_template (code, name, subject, body) VALUES ('TICKET_REOPENED_STAFF', 'Заявка возвращена в работу', 'Заявка {{ticketNumber}} возвращена в работу', E'Заявитель {{requesterName}} сообщил(а), что проблема по заявке {{ticketNumber}} «{{title}}» не решена.\nКомментарий: {{comment}}\nИсполнитель: {{assigneeName}}.\n\nОткрыть заявку: {{ticketUrl}}');

INSERT INTO notification_template (code, name, subject, body) VALUES ('TICKET_ESCALATED', 'Эскалация заявки', 'Эскалация: заявка {{ticketNumber}}', E'Заявка {{ticketNumber}} «{{title}}» эскалирована администратором.\nПричина: {{comment}}\nИсполнитель: {{assigneeName}}, группа: {{groupName}}. Приоритет: {{priority}}.\n\nОткрыть заявку: {{ticketUrl}}');

INSERT INTO notification_template (code, name, subject, body) VALUES ('SLA_WARNING', 'Угроза нарушения SLA', 'SLA под угрозой: заявка {{ticketNumber}}', E'По заявке {{ticketNumber}} «{{title}}» приближается срок SLA.\nСрок первой реакции: {{responseDueAt}}. Срок решения: {{resolutionDueAt}}.\nИсполнитель: {{assigneeName}}.\n\nОткрыть заявку: {{ticketUrl}}');

INSERT INTO notification_template (code, name, subject, body) VALUES ('SLA_BREACHED', 'Нарушение SLA', 'Нарушен SLA: заявка {{ticketNumber}}', E'По заявке {{ticketNumber}} «{{title}}» нарушен срок SLA.\nСрок первой реакции: {{responseDueAt}}. Срок решения: {{resolutionDueAt}}.\nИсполнитель: {{assigneeName}}. Приоритет: {{priority}}.\n\nОткрыть заявку: {{ticketUrl}}');

INSERT INTO notification_template (code, name, subject, body) VALUES ('SLA_DIGEST_OPERATOR', 'Сводка по SLA (операторам)', 'Сводка по срокам SLA', E'Здравствуйте, {{recipientName}}!\n\nЗаявки с угрозой или нарушением SLA:\n{{ticketsList}}');
