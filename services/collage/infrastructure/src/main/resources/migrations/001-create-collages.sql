-- No foreign key to users: that table lives in another service's database.
-- Cleanup on account deletion will be driven by the UserDeleted event (Kafka step).
CREATE TABLE collages (
    id             UUID PRIMARY KEY,
    user_id        UUID         NOT NULL,
    title          VARCHAR(100) NOT NULL,
    canvas_width   INTEGER      NOT NULL,
    canvas_height  INTEGER      NOT NULL,
    status         VARCHAR(16)  NOT NULL,
    image_key      VARCHAR(255),
    failure_reason VARCHAR(500),
    created_at     TIMESTAMPTZ  NOT NULL,
    updated_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT ck_collages_status CHECK (status IN ('RENDERING', 'READY', 'FAILED'))
);
CREATE INDEX ix_collages_user_created ON collages (user_id, created_at DESC);
CREATE INDEX ix_collages_rendering ON collages (created_at) WHERE status = 'RENDERING';

CREATE TABLE collage_layers (
    collage_id UUID             NOT NULL REFERENCES collages (id) ON DELETE CASCADE,
    position   INTEGER          NOT NULL,
    item_id    UUID             NOT NULL,
    x          DOUBLE PRECISION NOT NULL,
    y          DOUBLE PRECISION NOT NULL,
    scale      DOUBLE PRECISION NOT NULL,
    rotation   DOUBLE PRECISION NOT NULL,
    z_index    INTEGER          NOT NULL,
    PRIMARY KEY (collage_id, position)
);
