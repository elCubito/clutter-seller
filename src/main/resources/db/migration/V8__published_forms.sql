-- Claude also publishes the forms. Such a form stays until the owner has seen the remarks.
ALTER TABLE form_filling
    DROP CONSTRAINT form_filling_status_ck,
    ADD CONSTRAINT form_filling_status_ck
        CHECK (status IN ('QUEUED', 'RUNNING', 'PUBLISHED', 'FILLED', 'LOGIN_REQUIRED', 'FAILED', 'STOPPED')),
    -- Work on it has begun at some point, so the item may be online even if the form failed or was stopped.
    ADD COLUMN maybe_published boolean NOT NULL DEFAULT false;

UPDATE form_filling
SET maybe_published = true
WHERE status NOT IN ('QUEUED', 'LOGIN_REQUIRED');
