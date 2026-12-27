-- Items, their per-marketplace listings and photo metadata (Stage 1).
-- Enum columns are varchar + CHECK so the database rejects values the code does not know.

CREATE TABLE item (
    id             uuid PRIMARY KEY,
    version        bigint        NOT NULL,
    status         varchar(32)   NOT NULL,
    failure_reason varchar(32),
    note           varchar(1000),
    created_at     timestamptz   NOT NULL,
    updated_at     timestamptz   NOT NULL,
    CONSTRAINT item_status_ck
        CHECK (status IN ('NEW', 'PROCESSING', 'READY_FOR_REVIEW', 'GENERATION_FAILED', 'APPROVED', 'LISTED')),
    CONSTRAINT item_failure_reason_ck
        CHECK (failure_reason IN ('INVALID_OUTPUT', 'TIMEOUT', 'RATE_LIMITED')),
    CONSTRAINT item_failure_reason_iff_failed_ck
        CHECK ((status = 'GENERATION_FAILED') = (failure_reason IS NOT NULL))
);

CREATE INDEX item_created_at_idx ON item (created_at DESC);

CREATE TABLE listing (
    id          uuid PRIMARY KEY,
    item_id     uuid          NOT NULL REFERENCES item (id) ON DELETE CASCADE,
    marketplace varchar(16)   NOT NULL,
    selected    boolean       NOT NULL,
    listed_at   timestamptz,
    url         varchar(2048),
    CONSTRAINT listing_marketplace_ck CHECK (marketplace IN ('OLX', 'VINTED')),
    -- Also serves as the index for the item_id foreign key (leading column).
    CONSTRAINT listing_item_marketplace_uk UNIQUE (item_id, marketplace),
    CONSTRAINT listing_url_requires_listed_at_ck CHECK (url IS NULL OR listed_at IS NOT NULL)
);

CREATE TABLE photo (
    id         uuid PRIMARY KEY,
    version    bigint      NOT NULL,
    item_id    uuid        NOT NULL REFERENCES item (id) ON DELETE CASCADE,
    position   integer     NOT NULL,
    size_bytes bigint      NOT NULL,
    width      integer     NOT NULL,
    height     integer     NOT NULL,
    created_at timestamptz NOT NULL,
    CONSTRAINT photo_position_ck CHECK (position >= 0),
    -- Checked at commit, not per statement, so photos can swap positions within one transaction.
    -- Also serves as the index for the item_id foreign key (leading column).
    CONSTRAINT photo_item_position_uk UNIQUE (item_id, position) DEFERRABLE INITIALLY DEFERRED
);
