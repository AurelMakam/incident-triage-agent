CREATE TABLE incident (
    id UUID PRIMARY KEY,
    external_reference VARCHAR(255),
    title VARCHAR(500) NOT NULL,
    description TEXT,
    source VARCHAR(30) NOT NULL,
    application_name VARCHAR(255),
    affected_service VARCHAR(255),
    environment VARCHAR(30) NOT NULL DEFAULT 'UNKNOWN',
    category VARCHAR(40) NOT NULL DEFAULT 'UNKNOWN',
    severity VARCHAR(20) NOT NULL DEFAULT 'UNKNOWN',
    priority VARCHAR(20) NOT NULL DEFAULT 'UNKNOWN',
    category_provenance VARCHAR(30) NOT NULL DEFAULT 'UNSPECIFIED',
    severity_provenance VARCHAR(30) NOT NULL DEFAULT 'UNSPECIFIED',
    priority_provenance VARCHAR(30) NOT NULL DEFAULT 'UNSPECIFIED',
    status VARCHAR(40) NOT NULL,
    assigned_team VARCHAR(255),
    correlation_id VARCHAR(255),
    detected_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    version BIGINT NOT NULL DEFAULT 0,

    CONSTRAINT ck_incident_title_nonblank CHECK (btrim(title) <> ''),
    CONSTRAINT ck_incident_external_reference_length CHECK (external_reference IS NULL OR char_length(external_reference) <= 255),
    CONSTRAINT ck_incident_source_enum CHECK (source IN ('MONITORING', 'ITSM', 'API', 'MANUAL', 'SIMULATOR')),
    CONSTRAINT ck_incident_environment_enum CHECK (environment IN ('DEVELOPMENT', 'QA', 'UAT', 'PRODUCTION', 'UNKNOWN')),
    CONSTRAINT ck_incident_category_enum CHECK (category IN ('APPLICATION', 'DATABASE', 'INFRASTRUCTURE', 'NETWORK', 'SECURITY', 'DATA_PIPELINE', 'INTEGRATION', 'UNKNOWN')),
    CONSTRAINT ck_incident_severity_enum CHECK (severity IN ('SEV1', 'SEV2', 'SEV3', 'SEV4', 'UNKNOWN')),
    CONSTRAINT ck_incident_priority_enum CHECK (priority IN ('P1', 'P2', 'P3', 'P4', 'UNKNOWN')),
    CONSTRAINT ck_incident_category_provenance_enum CHECK (category_provenance IN ('UNSPECIFIED', 'SOURCE_SYSTEM', 'HUMAN')),
    CONSTRAINT ck_incident_severity_provenance_enum CHECK (severity_provenance IN ('UNSPECIFIED', 'SOURCE_SYSTEM', 'HUMAN')),
    CONSTRAINT ck_incident_priority_provenance_enum CHECK (priority_provenance IN ('UNSPECIFIED', 'SOURCE_SYSTEM', 'HUMAN')),
    CONSTRAINT ck_incident_status_enum CHECK (status IN ('OPEN', 'TRIAGING', 'UNDER_INVESTIGATION', 'MITIGATING', 'MONITORING', 'RESOLVED', 'CLOSED', 'CANCELLED')),
    CONSTRAINT ck_incident_updated_at CHECK (updated_at >= created_at)
);

CREATE INDEX idx_incident_status_created
    ON incident (status, created_at DESC);

CREATE INDEX idx_incident_correlation_id
    ON incident (correlation_id);

CREATE UNIQUE INDEX uk_incident_source_external_ref
    ON incident (source, external_reference)
    WHERE external_reference IS NOT NULL;

CREATE TABLE evidence_reference (
    id UUID PRIMARY KEY,
    incident_id UUID NOT NULL REFERENCES incident(id) ON DELETE CASCADE,
    evidence_type VARCHAR(30) NOT NULL,
    source_system VARCHAR(255),
    resource_reference TEXT NOT NULL,
    description TEXT,
    observed_at TIMESTAMPTZ,
    content_hash VARCHAR(128),
    created_at TIMESTAMPTZ NOT NULL,

    CONSTRAINT ck_evidence_resource_reference_nonblank CHECK (btrim(resource_reference) <> ''),
    CONSTRAINT ck_evidence_type_enum CHECK (evidence_type IN ('LOGS', 'METRICS', 'TRACE', 'ALERT', 'DEPLOYMENT', 'CONFIGURATION', 'RUNBOOK', 'TICKET', 'OTHER')),
    CONSTRAINT ck_evidence_source_system_length CHECK (source_system IS NULL OR char_length(source_system) <= 255),
    CONSTRAINT ck_evidence_content_hash_length CHECK (content_hash IS NULL OR char_length(content_hash) <= 128)
);

CREATE INDEX idx_evidence_incident_observed
    ON evidence_reference (incident_id, observed_at);
