CREATE TABLE category (
    id                     bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name                   varchar(100)    NOT NULL,
    parent_id              bigint          NULL REFERENCES category (id) ON DELETE RESTRICT,
    sla_response_minutes   int             NULL CHECK (sla_response_minutes > 0),
    sla_resolution_minutes int             NULL CHECK (sla_resolution_minutes > 0),
    default_priority       ticket_priority NULL,
    is_active              boolean         NOT NULL DEFAULT true,
    created_at             timestamptz     NOT NULL DEFAULT now(),
    updated_at             timestamptz     NOT NULL DEFAULT now(),
    CONSTRAINT ck_category_root_sla CHECK (parent_id IS NOT NULL OR (sla_response_minutes IS NOT NULL AND sla_resolution_minutes IS NOT NULL)),
    CONSTRAINT ck_category_sla_pair CHECK ((sla_response_minutes IS NULL) = (sla_resolution_minutes IS NULL)),
    CONSTRAINT ck_category_sla_order CHECK (sla_resolution_minutes IS NULL OR sla_response_minutes IS NULL OR sla_resolution_minutes >= sla_response_minutes)
);
CREATE UNIQUE INDEX ux_category_parent_name ON category (COALESCE(parent_id, 0), lower(name));
CREATE INDEX ix_category_parent ON category (parent_id);

CREATE TABLE executor_group (
    id         bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name       varchar(100) NOT NULL,
    created_at timestamptz  NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX ux_executor_group_name ON executor_group (lower(name));

CREATE TABLE user_group (
    user_id  bigint NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    group_id bigint NOT NULL REFERENCES executor_group (id) ON DELETE CASCADE,
    PRIMARY KEY (user_id, group_id)
);
CREATE INDEX ix_user_group_group ON user_group (group_id);

CREATE TABLE category_group (
    category_id bigint NOT NULL REFERENCES category (id) ON DELETE CASCADE,
    group_id    bigint NOT NULL REFERENCES executor_group (id) ON DELETE CASCADE,
    PRIMARY KEY (category_id, group_id)
);
CREATE INDEX ix_category_group_group ON category_group (group_id);
