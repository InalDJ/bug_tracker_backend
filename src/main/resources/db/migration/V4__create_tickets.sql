CREATE TABLE ticket (
    id                     bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    number                 varchar(20)     NOT NULL,
    title                  varchar(255)    NOT NULL,
    description            text            NOT NULL,
    status                 ticket_status   NOT NULL DEFAULT 'NEW',
    priority               ticket_priority NOT NULL DEFAULT 'MEDIUM',
    impact                 impact_level    NULL,
    urgency                impact_level    NULL,
    requester_id           bigint          NOT NULL REFERENCES users (id),
    assignee_id            bigint          NULL REFERENCES users (id),
    assigned_group_id      bigint          NULL REFERENCES executor_group (id) ON DELETE SET NULL,
    category_id            bigint          NULL REFERENCES category (id),
    resolution             text            NULL,
    created_at             timestamptz     NOT NULL,
    updated_at             timestamptz     NOT NULL,
    first_response_at      timestamptz     NULL,
    resolved_at            timestamptz     NULL,
    closed_at              timestamptz     NULL,
    auto_close_at          timestamptz     NULL,
    response_due_at        timestamptz     NOT NULL,
    response_warning_at    timestamptz     NOT NULL,
    resolution_due_at      timestamptz     NOT NULL,
    resolution_warning_at  timestamptz     NOT NULL,
    response_warned_at     timestamptz     NULL,
    resolution_warned_at   timestamptz     NULL,
    response_breached_at   timestamptz     NULL,
    resolution_breached_at timestamptz     NULL,
    rating                 smallint        NULL,
    rating_comment         varchar(1000)   NULL,
    rated_at               timestamptz     NULL,
    version                bigint          NOT NULL DEFAULT 0,
    search_vector          tsvector GENERATED ALWAYS AS (
        to_tsvector('russian', coalesce(title, '') || ' ' || coalesce(description, '') || ' ' || coalesce(resolution, ''))
    ) STORED,
    CONSTRAINT ux_ticket_number UNIQUE (number),
    CONSTRAINT ck_ticket_title CHECK (char_length(btrim(title)) BETWEEN 3 AND 255),
    CONSTRAINT ck_ticket_description CHECK (char_length(description) BETWEEN 1 AND 2000),
    CONSTRAINT ck_ticket_impact_urgency CHECK ((impact IS NULL) = (urgency IS NULL)),
    CONSTRAINT ck_ticket_rating CHECK (rating BETWEEN 1 AND 5),
    CONSTRAINT ck_ticket_resolved CHECK (status <> 'RESOLVED' OR resolved_at IS NOT NULL),
    CONSTRAINT ck_ticket_closed CHECK (status <> 'CLOSED' OR closed_at IS NOT NULL),
    CONSTRAINT ck_ticket_rating_closed CHECK (rating IS NULL OR status = 'CLOSED')
);
CREATE INDEX ix_ticket_status ON ticket (status);
CREATE INDEX ix_ticket_category ON ticket (category_id);
CREATE INDEX ix_ticket_created_at ON ticket (created_at);
CREATE INDEX ix_ticket_assignee ON ticket (assignee_id);
CREATE INDEX ix_ticket_requester ON ticket (requester_id);
CREATE INDEX ix_ticket_group ON ticket (assigned_group_id);
CREATE INDEX ix_ticket_queue ON ticket (status, priority DESC, created_at);
CREATE INDEX ix_ticket_search ON ticket USING gin (search_vector);
CREATE INDEX ix_ticket_resolution_due_active ON ticket (resolution_due_at)
    WHERE status IN ('NEW', 'IN_PROGRESS', 'AWAITING_REQUESTER');
CREATE INDEX ix_ticket_auto_close ON ticket (auto_close_at) WHERE status = 'RESOLVED';

CREATE TABLE ticket_number_counter (
    day        date PRIMARY KEY,
    last_value int  NOT NULL
);
