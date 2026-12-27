-- Price set by the owner during the review (Stage 5), in PLN.

ALTER TABLE item
    ADD COLUMN price numeric(10, 2),
    ADD CONSTRAINT item_price_ck CHECK (price > 0),
    ADD CONSTRAINT item_price_after_approval_ck
        CHECK (price IS NOT NULL OR status IN ('NEW', 'PROCESSING', 'GENERATION_FAILED', 'READY_FOR_REVIEW'));
