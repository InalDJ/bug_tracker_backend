CREATE TABLE notification_template (
    code       varchar(50)  PRIMARY KEY,
    name       varchar(255) NOT NULL,
    subject    varchar(255) NOT NULL,
    body       text         NOT NULL,
    is_enabled boolean      NOT NULL DEFAULT true,
    updated_at timestamptz  NOT NULL DEFAULT now(),
    updated_by bigint       NULL REFERENCES users (id),
    CONSTRAINT ck_notification_template_body CHECK (char_length(body) <= 10000)
);

CREATE TABLE email_outbox (
    id                bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    recipient_user_id bigint        NULL REFERENCES users (id) ON DELETE SET NULL,
    recipient_email   varchar(255)  NOT NULL,
    subject           varchar(255)  NOT NULL,
    body              text          NOT NULL,
    ticket_id         bigint        NULL REFERENCES ticket (id) ON DELETE SET NULL,
    status            varchar(10)   NOT NULL DEFAULT 'PENDING',
    attempts          int           NOT NULL DEFAULT 0,
    next_attempt_at   timestamptz   NOT NULL DEFAULT now(),
    last_error        varchar(1000) NULL,
    created_at        timestamptz   NOT NULL DEFAULT now(),
    sent_at           timestamptz   NULL,
    CONSTRAINT ck_email_outbox_status CHECK (status IN ('PENDING', 'SENT', 'FAILED'))
);
CREATE INDEX ix_email_outbox_pending ON email_outbox (next_attempt_at) WHERE status = 'PENDING';

CREATE TABLE notification (
    id         bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id    bigint        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    ticket_id  bigint        NULL REFERENCES ticket (id) ON DELETE CASCADE,
    type       varchar(50)   NOT NULL,
    title      varchar(255)  NOT NULL,
    body       varchar(1000) NOT NULL,
    created_at timestamptz   NOT NULL,
    read_at    timestamptz   NULL
);
CREATE INDEX ix_notification_user_created ON notification (user_id, created_at DESC);
CREATE INDEX ix_notification_unread ON notification (user_id) WHERE read_at IS NULL;
