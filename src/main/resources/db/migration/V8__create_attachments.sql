CREATE TABLE attachment (
    id            bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    ticket_id     bigint       NOT NULL REFERENCES ticket (id) ON DELETE CASCADE,
    comment_id    bigint       NULL REFERENCES comment (id) ON DELETE CASCADE,
    uploader_id   bigint       NOT NULL REFERENCES users (id),
    original_name varchar(255) NOT NULL,
    content_type  varchar(100) NOT NULL,
    size_bytes    bigint       NOT NULL,
    storage_key   uuid         NOT NULL,
    sha256        char(64)     NOT NULL,
    is_internal   boolean      NOT NULL DEFAULT false,
    created_at    timestamptz  NOT NULL,
    CONSTRAINT ux_attachment_storage_key UNIQUE (storage_key),
    CONSTRAINT ck_attachment_size CHECK (size_bytes > 0)
);
CREATE INDEX ix_attachment_ticket ON attachment (ticket_id);
