CREATE TABLE comment (
    id          bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    ticket_id   bigint      NOT NULL REFERENCES ticket (id) ON DELETE CASCADE,
    author_id   bigint      NOT NULL REFERENCES users (id),
    body        text        NOT NULL,
    is_internal boolean     NOT NULL DEFAULT false,
    created_at  timestamptz NOT NULL,
    CONSTRAINT ck_comment_body CHECK (char_length(body) BETWEEN 1 AND 4000)
);
CREATE INDEX ix_comment_ticket ON comment (ticket_id, created_at);

CREATE TABLE ticket_status_history (
    id          bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    ticket_id   bigint        NOT NULL REFERENCES ticket (id) ON DELETE CASCADE,
    changed_by  bigint        NULL REFERENCES users (id),
    from_status ticket_status NOT NULL,
    to_status   ticket_status NOT NULL,
    changed_at  timestamptz   NOT NULL,
    comment_id  bigint        NULL REFERENCES comment (id)
);
CREATE INDEX ix_status_history_ticket ON ticket_status_history (ticket_id, changed_at);

CREATE TABLE ticket_event (
    id         bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    ticket_id  bigint       NOT NULL REFERENCES ticket (id) ON DELETE CASCADE,
    actor_id   bigint       NULL REFERENCES users (id),
    type       varchar(40)  NOT NULL,
    old_value  varchar(500) NULL,
    new_value  varchar(500) NULL,
    created_at timestamptz  NOT NULL
);
CREATE INDEX ix_ticket_event_ticket ON ticket_event (ticket_id, created_at);
