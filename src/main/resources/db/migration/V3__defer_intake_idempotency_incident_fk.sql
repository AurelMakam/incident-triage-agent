ALTER TABLE intake_idempotency_record
    ADD CONSTRAINT fk_intake_idempotency_incident
    FOREIGN KEY (incident_id)
    REFERENCES incident(id)
    DEFERRABLE INITIALLY DEFERRED;
