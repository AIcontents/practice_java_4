-- Демонстрационные данные (только профиль demo). Повторяемая миграция, идемпотентная:
-- заявки с префиксом [DEMO] добавляются один раз, повторный запуск ничего не дублирует.
-- Времена заданы относительно момента применения миграции.

DROP TABLE IF EXISTS demo_seed;

CREATE TEMP TABLE demo_seed (
    title         VARCHAR(200),
    category_name VARCHAR(100),
    priority      VARCHAR(10),
    status        VARCHAR(20),
    created_ago   INTERVAL,
    due_in        INTERVAL,      -- отрицательное значение: срок уже истёк
    started_ago   INTERVAL,      -- когда заявку взяли в работу (NULL - не брали)
    closed_ago    INTERVAL,      -- когда закрыли/отменили (NULL - открыта)
    description   TEXT
);

INSERT INTO demo_seed VALUES
    ('[DEMO] Не работает VPN из дома', 'Сеть и интернет', 'HIGH', 'NEW',
     INTERVAL '2 days', INTERVAL '-1 day', NULL, NULL, 'После обновления клиента не устанавливается соединение.'),
    ('[DEMO] Не приходит почта от внешних адресов', 'Электронная почта', 'HIGH', 'IN_PROGRESS',
     INTERVAL '3 days', INTERVAL '-2 hours', INTERVAL '2 days', NULL, 'Письма от клиентов не доходят с понедельника.'),
    ('[DEMO] Установить Docker на рабочую станцию', 'Программное обеспечение', 'LOW', 'NEW',
     INTERVAL '1 day', INTERVAL '5 days', NULL, NULL, NULL),
    ('[DEMO] Заменить мышь', 'Оборудование', 'LOW', 'RESOLVED',
     INTERVAL '6 days', INTERVAL '2 days', INTERVAL '5 days', INTERVAL '4 days', 'Колесо прокрутки не работает.'),
    ('[DEMO] Сброс пароля учётной записи', 'Доступ и учётные записи', 'MEDIUM', 'RESOLVED',
     INTERVAL '4 days', NULL, INTERVAL '4 days' - INTERVAL '30 minutes', INTERVAL '3 days 22 hours', NULL),
    ('[DEMO] Принтер на 3 этаже не печатает', 'Оборудование', 'MEDIUM', 'IN_PROGRESS',
     INTERVAL '1 day', INTERVAL '2 days', INTERVAL '20 hours', NULL, 'Очередь печати зависает.'),
    ('[DEMO] Дубликат заявки на доступ к CRM', 'Доступ и учётные записи', 'LOW', 'CANCELLED',
     INTERVAL '5 days', INTERVAL '1 day', NULL, INTERVAL '5 days' - INTERVAL '1 hour', 'Заявка создана повторно.'),
    ('[DEMO] Медленно работает внутренний портал', 'Прочее', 'MEDIUM', 'NEW',
     INTERVAL '12 hours', INTERVAL '3 days', NULL, NULL, 'Страницы открываются более 10 секунд.'),
    ('[DEMO] Настроить второй монитор', 'Оборудование', 'LOW', 'RESOLVED',
     INTERVAL '8 days', INTERVAL '3 days', INTERVAL '7 days', INTERVAL '6 days', NULL),
    ('[DEMO] Ошибка при открытии бухгалтерской программы', 'Программное обеспечение', 'HIGH', 'RESOLVED',
     INTERVAL '2 days', INTERVAL '1 day', INTERVAL '2 days' - INTERVAL '1 hour', INTERVAL '1 day', 'Код ошибки 0x80070005.');

INSERT INTO tickets (title, description, category_id, priority, status, created_at, due_at, closed_at)
SELECT s.title,
       s.description,
       c.id,
       s.priority,
       s.status,
       now() - s.created_ago,
       now() + s.due_in,
       now() - s.closed_ago
FROM demo_seed s
JOIN categories c ON c.name = s.category_name
WHERE NOT EXISTS (SELECT 1 FROM tickets t WHERE t.title = s.title);

-- История: создание
INSERT INTO ticket_status_history (ticket_id, from_status, to_status, changed_at, comment)
SELECT t.id, NULL, 'NEW', t.created_at, 'Заявка создана'
FROM tickets t
JOIN demo_seed s ON s.title = t.title
WHERE NOT EXISTS (SELECT 1 FROM ticket_status_history h WHERE h.ticket_id = t.id);

-- История: взятие в работу
INSERT INTO ticket_status_history (ticket_id, from_status, to_status, changed_at, comment)
SELECT t.id, 'NEW', 'IN_PROGRESS', now() - s.started_ago, 'Взято в работу'
FROM demo_seed s
JOIN tickets t ON t.title = s.title
WHERE s.started_ago IS NOT NULL
  AND NOT EXISTS (
      SELECT 1 FROM ticket_status_history h WHERE h.ticket_id = t.id AND h.to_status = 'IN_PROGRESS'
  );

-- История: решение / отмена
INSERT INTO ticket_status_history (ticket_id, from_status, to_status, changed_at, comment)
SELECT t.id,
       CASE WHEN s.started_ago IS NULL THEN 'NEW' ELSE 'IN_PROGRESS' END,
       s.status,
       t.closed_at,
       CASE s.status WHEN 'RESOLVED' THEN 'Проблема решена' ELSE 'Заявка отменена' END
FROM demo_seed s
JOIN tickets t ON t.title = s.title
WHERE s.closed_ago IS NOT NULL
  AND NOT EXISTS (
      SELECT 1 FROM ticket_status_history h WHERE h.ticket_id = t.id AND h.to_status = s.status
  );

DROP TABLE demo_seed;
