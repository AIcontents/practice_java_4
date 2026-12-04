-- V1: базовая схема сервиса обработки заявок.
--
-- Политика миграций (см. docs/04-ci-cd.md): только обратно совместимые изменения -
-- добавление таблиц, колонок (NULL/DEFAULT) и индексов. Переименование и удаление
-- откладывается на следующий релиз, чтобы предыдущая версия приложения продолжала
-- работать на новой схеме (возврат к предыдущему образу без отката БД).

CREATE TABLE categories (
    id   BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name VARCHAR(100) NOT NULL,
    CONSTRAINT ck_categories_name_not_blank CHECK (length(btrim(name)) > 0)
);

-- Уникальность названия без учёта регистра
CREATE UNIQUE INDEX uq_categories_name_lower ON categories (lower(name));

CREATE TABLE tickets (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    title       VARCHAR(200) NOT NULL,
    description TEXT,
    category_id BIGINT       NOT NULL REFERENCES categories (id),
    priority    VARCHAR(10)  NOT NULL DEFAULT 'MEDIUM',
    status      VARCHAR(20)  NOT NULL DEFAULT 'NEW',
    created_at  TIMESTAMPTZ  NOT NULL,
    due_at      TIMESTAMPTZ,
    closed_at   TIMESTAMPTZ,
    CONSTRAINT ck_tickets_title_not_blank CHECK (length(btrim(title)) > 0),
    CONSTRAINT ck_tickets_priority CHECK (priority IN ('LOW', 'MEDIUM', 'HIGH')),
    CONSTRAINT ck_tickets_status CHECK (status IN ('NEW', 'IN_PROGRESS', 'RESOLVED', 'CANCELLED')),
    -- время закрытия задано тогда и только тогда, когда заявка завершена (RESOLVED/CANCELLED)
    CONSTRAINT ck_tickets_closed_at_consistency CHECK (
        (status IN ('RESOLVED', 'CANCELLED') AND closed_at IS NOT NULL)
        OR (status IN ('NEW', 'IN_PROGRESS') AND closed_at IS NULL)
    ),
    CONSTRAINT ck_tickets_closed_after_created CHECK (closed_at IS NULL OR closed_at >= created_at)
);

CREATE INDEX idx_tickets_created_at ON tickets (created_at);
CREATE INDEX idx_tickets_category ON tickets (category_id);
CREATE INDEX idx_tickets_status ON tickets (status);
-- быстрый поиск просроченных: открытые заявки с заданным сроком
CREATE INDEX idx_tickets_open_due ON tickets (due_at) WHERE status IN ('NEW', 'IN_PROGRESS');

CREATE TABLE ticket_status_history (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    ticket_id   BIGINT      NOT NULL REFERENCES tickets (id) ON DELETE CASCADE,
    from_status VARCHAR(20),
    to_status   VARCHAR(20) NOT NULL,
    changed_at  TIMESTAMPTZ NOT NULL,
    comment     VARCHAR(500),
    CONSTRAINT ck_history_from_status CHECK (
        from_status IS NULL OR from_status IN ('NEW', 'IN_PROGRESS', 'RESOLVED', 'CANCELLED')
    ),
    CONSTRAINT ck_history_to_status CHECK (to_status IN ('NEW', 'IN_PROGRESS', 'RESOLVED', 'CANCELLED'))
);

CREATE INDEX idx_history_ticket ON ticket_status_history (ticket_id, id);
