-- Listing items without a review of the draft in between.

-- Marketplaces chosen when the photos were sent, e.g. 'OLX,VINTED'. Emptied by the approval.
ALTER TABLE item
    ADD COLUMN wanted_marketplaces varchar(64) NOT NULL DEFAULT '',
    -- The owner has to approve the item, because something is missing or because they want to.
    ADD COLUMN left_to_owner boolean NOT NULL DEFAULT false;

-- Forms waiting to be filled in by Claude in Chrome, being filled in, or waiting for the owner to publish them.
CREATE TABLE form_filling (
    id             uuid PRIMARY KEY,
    version        bigint      NOT NULL,
    item_id        uuid        NOT NULL REFERENCES item (id) ON DELETE CASCADE,
    marketplace    varchar(16) NOT NULL,
    status         varchar(16) NOT NULL,
    failure_reason varchar(32),
    to_check       jsonb       NOT NULL,
    fingerprint    varchar(64),
    requested_at   timestamptz NOT NULL,
    CONSTRAINT form_filling_item_marketplace_uq UNIQUE (item_id, marketplace),
    CONSTRAINT form_filling_marketplace_ck CHECK (marketplace IN ('OLX', 'VINTED')),
    CONSTRAINT form_filling_status_ck
        CHECK (status IN ('QUEUED', 'RUNNING', 'FILLED', 'LOGIN_REQUIRED', 'FAILED', 'STOPPED')),
    CONSTRAINT form_filling_failure_reason_ck
        CHECK (failure_reason IN ('INVALID_OUTPUT', 'TIMEOUT', 'RATE_LIMITED', 'UNAVAILABLE')),
    CONSTRAINT form_filling_failure_reason_only_when_failed_ck CHECK (failure_reason IS NULL OR status = 'FAILED')
);
