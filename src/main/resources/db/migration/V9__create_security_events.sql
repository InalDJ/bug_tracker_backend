CREATE TABLE security_event (
    id         bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    type       varchar(40)   NOT NULL,
    username   varchar(100)  NULL,
    user_id    bigint        NULL REFERENCES users (id) ON DELETE SET NULL,
    ip         varchar(45)   NULL,
    method     varchar(10)   NULL,
    path       varchar(255)  NULL,
    details    varchar(1000) NULL,
    created_at timestamptz   NOT NULL
);
CREATE INDEX ix_security_event_created ON security_event (created_at);
CREATE INDEX ix_security_event_username ON security_event (lower(username), created_at);
