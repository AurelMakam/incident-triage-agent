ALTER TABLE outbox_event
    ADD COLUMN claim_token UUID,
    ADD COLUMN claim_until TIMESTAMPTZ,
    ADD COLUMN next_attempt_at TIMESTAMPTZ,
    ADD COLUMN failed_at TIMESTAMPTZ,
    ADD COLUMN failure_code VARCHAR(100);

UPDATE outbox_event
SET next_attempt_at = clock_timestamp()
WHERE next_attempt_at IS NULL;

ALTER TABLE outbox_event
    ALTER COLUMN next_attempt_at SET NOT NULL,
    ALTER COLUMN next_attempt_at SET DEFAULT now(),
    ADD CONSTRAINT ck_outbox_publish_attempts_nonnegative
        CHECK (publish_attempts >= 0),
    ADD CONSTRAINT ck_outbox_claim_pair
        CHECK ((claim_token IS NULL AND claim_until IS NULL)
            OR (claim_token IS NOT NULL AND claim_until IS NOT NULL)),
    ADD CONSTRAINT ck_outbox_not_published_and_failed
        CHECK (published_at IS NULL OR failed_at IS NULL),
    ADD CONSTRAINT ck_outbox_terminal_has_no_claim
        CHECK ((published_at IS NULL AND failed_at IS NULL)
            OR (claim_token IS NULL AND claim_until IS NULL));

CREATE INDEX idx_outbox_due
    ON outbox_event (next_attempt_at, occurred_at, id)
    WHERE published_at IS NULL AND failed_at IS NULL;
