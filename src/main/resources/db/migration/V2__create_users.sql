CREATE TABLE users (
    id                   bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    username             varchar(100) NOT NULL,
    password_hash        varchar(255) NOT NULL,
    full_name            varchar(255) NOT NULL,
    email                varchar(255) NOT NULL,
    role                 user_role    NOT NULL DEFAULT 'REQUESTER',
    is_active            boolean      NOT NULL DEFAULT true,
    created_at           timestamptz  NOT NULL DEFAULT now(),
    updated_at           timestamptz  NOT NULL DEFAULT now(),
    last_assigned_at     timestamptz  NULL,
    token_version        int          NOT NULL DEFAULT 0,
    must_change_password boolean      NOT NULL DEFAULT false,
    last_login_at        timestamptz  NULL
);
CREATE UNIQUE INDEX ux_users_username_lower ON users (lower(username));
CREATE UNIQUE INDEX ux_users_email_lower ON users (lower(email));
