-- Listing lifecycle (Stage 1b): PENDING -> ACTIVE -> CLOSED instead of selected / listed_at.
-- A listing row now exists only for a selected marketplace.

ALTER TABLE listing
    ADD COLUMN status       varchar(16),
    ADD COLUMN closed_at    timestamptz,
    ADD COLUMN close_reason varchar(16),
    ADD COLUMN sold_price   numeric(10, 2);

DELETE FROM listing WHERE NOT selected AND listed_at IS NULL;

UPDATE listing SET status = CASE WHEN listed_at IS NULL THEN 'PENDING' ELSE 'ACTIVE' END;

ALTER TABLE listing
    ALTER COLUMN status SET NOT NULL,
    DROP COLUMN selected,
    DROP CONSTRAINT listing_url_requires_listed_at_ck,
    ADD CONSTRAINT listing_status_ck CHECK (status IN ('PENDING', 'ACTIVE', 'CLOSED')),
    ADD CONSTRAINT listing_close_reason_ck CHECK (close_reason IN ('SOLD', 'EXPIRED', 'WITHDRAWN')),
    ADD CONSTRAINT listing_published_unless_pending_ck
        CHECK ((status = 'PENDING') = (url IS NULL) AND (status = 'PENDING') = (listed_at IS NULL)),
    ADD CONSTRAINT listing_close_data_iff_closed_ck
        CHECK ((status = 'CLOSED') = (closed_at IS NOT NULL) AND (status = 'CLOSED') = (close_reason IS NOT NULL)),
    -- IS NOT DISTINCT FROM, because a CHECK that evaluates to NULL passes.
    ADD CONSTRAINT listing_sold_price_ck
        CHECK (sold_price IS NULL OR (sold_price > 0 AND close_reason IS NOT DISTINCT FROM 'SOLD')),
    ADD CONSTRAINT listing_url_uk UNIQUE (url);

-- An item can be sold only once.
CREATE UNIQUE INDEX listing_one_sale_per_item_uk ON listing (item_id) WHERE close_reason = 'SOLD';

ALTER TABLE item
    DROP CONSTRAINT item_status_ck,
    ADD CONSTRAINT item_status_ck
        CHECK (status IN ('NEW', 'PROCESSING', 'READY_FOR_REVIEW', 'GENERATION_FAILED', 'APPROVED', 'LISTED',
                          'SOLD', 'ARCHIVED'));
