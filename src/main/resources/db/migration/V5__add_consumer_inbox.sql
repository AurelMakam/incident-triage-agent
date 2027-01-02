CREATE TABLE inbox_event (
    consumer_name VARCHAR(150) NOT NULL,
    event_id UUID NOT NULL,
    event_type VARCHAR(150) NOT NULL,
    envelope_fingerprint CHAR(64) NOT NULL,
    incident_id UUID,
    outcome VARCHAR(20) NOT NULL,
    received_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    processed_at TIMESTAMPTZ,
    last_error TEXT,

    CONSTRAINT pk_inbox_event PRIMARY KEY (consumer_name, event_id),
    CONSTRAINT ck_inbox_envelope_fingerprint
        CHECK (envelope_fingerprint ~ '^[0-9a-f]{64}$'),
    CONSTRAINT ck_inbox_outcome
        CHECK (outcome IN ('RESERVED', 'PROCESSED', 'SKIPPED')),
    CONSTRAINT ck_inbox_processed_outcome
        CHECK ((outcome = 'RESERVED' AND processed_at IS NULL)
            OR (outcome IN ('PROCESSED', 'SKIPPED') AND processed_at IS NOT NULL))
);

CREATE INDEX idx_inbox_incident
    ON inbox_event (incident_id, received_at);

CREATE INDEX idx_inbox_unresolved
    ON inbox_event (received_at)
    WHERE outcome = 'RESERVED';
