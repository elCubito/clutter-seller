-- Similar offers found by AI (Stage 4). Statistics are computed from them on every read, never stored.

CREATE TABLE price_research (
    item_id        uuid PRIMARY KEY REFERENCES item (id) ON DELETE CASCADE,
    version        bigint      NOT NULL,
    status         varchar(16) NOT NULL,
    failure_reason varchar(32),
    offers         jsonb       NOT NULL,
    updated_at     timestamptz NOT NULL,
    CONSTRAINT price_research_status_ck CHECK (status IN ('PENDING', 'DONE', 'FAILED')),
    CONSTRAINT price_research_failure_reason_ck
        CHECK (failure_reason IN ('INVALID_OUTPUT', 'TIMEOUT', 'RATE_LIMITED', 'UNAVAILABLE')),
    CONSTRAINT price_research_failure_reason_iff_failed_ck
        CHECK ((status = 'FAILED') = (failure_reason IS NOT NULL))
);
