-- Claude also publishes the forms. Such a form stays until the owner has seen the remarks.
ALTER TABLE form_filling
    DROP CONSTRAINT form_filling_status_ck,
    ADD CONSTRAINT form_filling_status_ck
        CHECK (status IN ('QUEUED', 'RUNNING', 'PUBLISHED', 'FILLED', 'LOGIN_REQUIRED', 'FAILED', 'STOPPED'));
