# AI-Powered Incident Triage Agent
## Technical Design Document — Domain Model, State Machines and Event Contracts

**Version:** 0.2 — Revised after project-owner review  
**Status:** Initial review decisions accepted; remaining design proposals open for review  
**Date:** 29 December 2026

---

## 1. Purpose and design principles

This document translates the project definition into a concrete first technical design. It covers the domain model, lifecycle state machines, PostgreSQL persistence, REST API, Kafka event contracts, human approval, action execution safety, and failure handling.

The objective is to make important decisions explicit before implementation. This is a review draft: names, fields, constraints, event payloads, and endpoint shapes can be changed together.

### Principles

1. PostgreSQL is the source of truth for domain state. Kafka transports events; it is not the system of record.
2. An incident and its AI assessments are separate. One incident can have multiple assessment versions.
3. Recommendations, approvals, and executions are separate concepts.
4. Deterministic application controls—not the LLM—enforce authorization and safety policy.
5. Consumers and integrations must tolerate duplicate messages and retries.
6. Human decisions must be auditable and bound to the exact action reviewed.
7. Begin with a modular Spring Boot application; extract deployable services only when justified.

## 2. Scope and assumptions

### Included

- Incident intake through REST.
- PostgreSQL persistence and asynchronous Kafka processing.
- AI-assisted triage using Spring AI and Amazon Bedrock.
- Deterministic and semantic evaluation.
- Recommendations and human approval/rejection.
- Controlled action execution using simulated remediation adapters.
- Audit, retry, and failure handling.

### Excluded from the initial MVP

- Direct production remediation.
- Automatic execution of high-impact actions without approval.
- Full ITSM integration and a graphical user interface.
- A distributed microservice deployment.
- A guarantee of exactly-once effects across PostgreSQL, Kafka, Bedrock, and arbitrary external systems.

### Assumptions

- An incident can have multiple assessments and recommendations.
- Each assessment is an immutable snapshot of one analysis run.
- A recommendation may be informational or may propose an action.
- Consequential actions require human approval.
- Approval applies only to the exact action parameters presented to the reviewer.
- External actions are simulated initially. All previously discussed diagnostic, escalation and remediation action types are included in the proposed simulator catalogue (Section 3.7).
- At most one approval request and one human decision round per recommendation in the MVP.
- Approval expiry is optional; a null expiry means no automatic time-based expiration.
- Deployed application data will reside in AWS. PostgreSQL remains the agreed database; the precise managed service and supporting storage choices remain open.
- Kafka event contracts will use JSON Schema from the beginning.
- A configurable evaluation failure mode controls routing for non-critical failures; hard safety gates remain mandatory.

## 3. Domain model

### 3.1 Main concepts

| Concept | Responsibility |
|---|---|
| `Incident` | Operational event requiring investigation or coordination. |
| `EvidenceReference` | Pointer to logs, metrics, traces, alerts, deployments, or other evidence. |
| `TriageAssessment` | One version of AI-assisted analysis. |
| `EvaluationResult` | Quality and safety evaluation of an assessment. |
| `Recommendation` | Proposed investigation step or remediation action. |
| `ApprovalRequest` | Human decision request for one specific consequential action. |
| `ActionExecution` | Tracks the logical execution of an approved action. |
| `AuditEntry` | Append-oriented record of important human and system activity. |

### 3.2 Relationships

```mermaid
erDiagram
    INCIDENT ||--o{ EVIDENCE_REFERENCE : has
    INCIDENT ||--o{ TRIAGE_ASSESSMENT : receives
    TRIAGE_ASSESSMENT ||--o{ EVALUATION_RESULT : evaluated_by
    TRIAGE_ASSESSMENT ||--o{ RECOMMENDATION : produces
    RECOMMENDATION ||--o| APPROVAL_REQUEST : may_require
    APPROVAL_REQUEST ||--o| ACTION_EXECUTION : authorizes
    INCIDENT ||--o{ AUDIT_ENTRY : records
```

A recommendation may be informational and have no approval request. A consequential recommendation requires exactly one approval request before execution; the cardinality is zero or one per recommendation. Approval authorizes one exact action definition, not an open-ended permission.

### 3.3 What exactly is an incident?

An **Incident** is a uniquely identifiable operational event that requires investigation, classification, impact assessment, coordination, or corrective action.

An incident is not necessarily the same as an alert. Several alerts may be correlated into one incident, and an incident may be reported manually without a monitoring alert.

```java
public class Incident {
    private UUID id;
    private String externalReference;
    private String title;
    private String description;
    private IncidentSource source;
    private String applicationName;
    private String affectedService;
    private Environment environment;
    private IncidentCategory category;
    private IncidentSeverity severity;
    private IncidentPriority priority;
    private IncidentStatus status;
    private Instant detectedAt;
    private Instant createdAt;
    private Instant updatedAt;
    private String assignedTeam;
    private String correlationId;
}
```

Suggested enums:

```java
public enum Environment {
    DEVELOPMENT, QA, UAT, PRODUCTION, UNKNOWN
}

public enum IncidentSeverity {
    SEV1, SEV2, SEV3, SEV4, UNKNOWN
}

public enum IncidentPriority {
    P1, P2, P3, P4, UNKNOWN
}

public enum IncidentCategory {
    APPLICATION, DATABASE, INFRASTRUCTURE, NETWORK,
    SECURITY, DATA_PIPELINE, INTEGRATION, UNKNOWN
}

public enum IncidentSource {
    MONITORING, ITSM, API, MANUAL, SIMULATOR
}
```

**Severity and priority are separate.** Severity describes impact; priority describes urgency considering impact, urgency, and business context. They should not be treated as interchangeable or mapped mechanically without an agreed policy.

The API may accept category, severity, and priority as optional input. Record whether a value came from a human/source system or was proposed by AI. Do not silently overwrite a human-confirmed value with an AI estimate.

### 3.4 Evidence references

Evidence should normally be referenced rather than copied into Kafka messages or incident rows. Large logs and trace payloads may contain sensitive data and exceed event-size limits.

```java
public class EvidenceReference {
    private UUID id;
    private UUID incidentId;
    private EvidenceType type;
    private String sourceSystem;
    private String resourceReference;
    private String description;
    private Instant observedAt;
    private String contentHash;
}

public enum EvidenceType {
    LOGS, METRICS, TRACE, ALERT, DEPLOYMENT,
    CONFIGURATION, RUNBOOK, TICKET, OTHER
}
```

`resourceReference` should be an opaque identifier or controlled URI resolved by an authorized integration. It must not become an unrestricted URL-fetching capability for the model.

### 3.5 Triage assessment

An assessment is the result of one analysis run. Preserve versions rather than overwriting the same record whenever the model is called.

```java
public class TriageAssessment {
    private UUID id;
    private UUID incidentId;
    private int version;
    private AssessmentStatus status;
    private String summary;
    private String impactAssessment;
    private String rootCauseHypothesis;
    private String proposedCategory;
    private String proposedSeverity;
    private String confidenceLabel;
    private List<String> supportingEvidenceIds;
    private List<String> missingInformation;
    private String modelProvider;
    private String modelId;
    private String promptVersion;
    private Instant startedAt;
    private Instant completedAt;
    private Instant createdAt;
}

public enum AssessmentStatus {
    REQUESTED, IN_PROGRESS, COMPLETED, EVALUATION_FAILED,
    NEEDS_MORE_INFORMATION, TECHNICAL_FAILURE, SUPERSEDED
}
```

Do not treat a model's self-reported confidence as a calibrated probability. If confidence is shown, define its meaning and validate it. A qualitative label is a reasonable prototype choice, but is not a substitute for evidence.

### 3.6 Evaluation result

Evaluation is a separate step. It assesses structural validity, evidence support, relevance, and policy compliance.

```java
public class EvaluationResult {
    private UUID id;
    private UUID assessmentId;
    private boolean passed;
    private String overallStatus;
    private Map<String, BigDecimal> dimensionScores;
    private List<String> detectedIssues;
    private List<String> improvementSuggestions;
    private String evaluatorVersion;
    private Instant evaluatedAt;
}
```

Possible dimensions:
- Output schema and required fields.
- Valid enum values and evidence references.
- Evidence grounding and relevance.
- Consistency between impact and proposed severity.
- Policy compliance.
- Action safety and authorization eligibility.

A high average score must never compensate for a critical policy violation. Critical checks are hard gates.

### 3.7 Recommendation

An assessment can produce zero, one, or multiple independently reviewable recommendations.

```java
public class Recommendation {
    private UUID id;
    private UUID assessmentId;
    private UUID incidentId;
    private RecommendationType type;
    private String title;
    private String rationale;
    private String expectedOutcome;
    private RiskLevel riskLevel;
    private boolean approvalRequired;
    private String actionType;
    private Map<String, Object> actionParameters;
    private String actionHash;
    private RecommendationStatus status;
    private Instant createdAt;
}

public enum RecommendationType {
    INVESTIGATE, GATHER_EVIDENCE, INFORM, REMEDIATE, ESCALATE
}

public enum RiskLevel {
    LOW, MEDIUM, HIGH, CRITICAL, UNKNOWN
}

public enum RecommendationStatus {
    PROPOSED, PENDING_APPROVAL, APPROVED, REJECTED,
    EXECUTION_PENDING, EXECUTED, FAILED, WITHDRAWN, SUPERSEDED
}
```

`actionParameters` must be validated against an allow-listed action schema. Do not accept arbitrary shell commands, scripts, SQL, or unrestricted tool arguments generated by the LLM.

#### Simulated action catalogue — proposed for review

Support all previously discussed action families, not just a single restart demonstration. The concrete type identifiers and parameter names below are proposals, to be finalized with the project owner before implementation. Every adapter targets synthetic fixtures only; even a simulated database modification or deployment must never connect to production.

| Action type | Example typed parameters | Classification |
|---|---|---|
| `CHECK_DATABASE_CONNECTIVITY` | databaseId, environment | Read-only |
| `INSPECT_LOGS` | serviceId, timeWindow, errorFilter | Read-only |
| `CHECK_SERVICE_HEALTH` | serviceId, environment | Read-only |
| `REVIEW_DEPLOYMENT` | serviceId, deploymentId | Read-only |
| `REVIEW_CONFIGURATION` | serviceId, configurationVersion | Read-only |
| `INSPECT_FAILED_BATCH` | jobId, runId | Read-only |
| `ESCALATE_INCIDENT` | incidentId, targetTeam | State-changing |
| `RESTART_SERVICE` | serviceId, environment | State-changing |
| `RETRY_BATCH` | jobId, runId | State-changing |
| `CHANGE_DATABASE_CONFIGURATION` | databaseId, settingId, proposedValue | State-changing; simulator only |
| `DEPLOY_APPLICATION` | serviceId, releaseId, environment | State-changing; simulator only |
| `ROLLBACK_DEPLOYMENT` | serviceId, deploymentId, environment | State-changing; simulator only |
| `CHANGE_INFRASTRUCTURE_CONFIGURATION` | resourceId, settingId, proposedValue | State-changing; simulator only |

All state-changing simulated operations require approval. Read-only diagnostic calls may run before approval only when explicitly allow-listed and independently authorized. Informational recommendations need not be executed. Risk and approval requirements are computed by application policy, not trusted from model output. Exact schemas, fixtures, effect semantics and retry rules are still open design work. Production remediation remains out of scope.

### 3.8 Approval request

An approval request is a human decision about one exact action. It should not be represented as an `approved` boolean on the incident.

```java
public class ApprovalRequest {
    private UUID id;
    private UUID incidentId;
    private UUID assessmentId;
    private UUID recommendationId;
    private String actionType;
    private Map<String, Object> actionParameters;
    private String actionHash;
    private ApprovalStatus status;
    private String requestedBy;
    private String reviewedBy;
    private String rejectionReason;
    private String reviewerComment;
    private Instant requestedAt;
    private Instant expiresAt;
    private Instant reviewedAt;
}

public enum ApprovalStatus {
    PENDING, APPROVED, REJECTED, EXPIRED, CANCELLED
}
```

The application calculates `actionHash` from a canonical representation of action type and parameters. At execution time, recompute and compare it. If the action changes, the old approval is invalid; create a new recommendation with its own approval request. Never reopen the original approval.

Approval should also be bound to the immutable recommendation and assessment versions. If newer evidence materially changes the recommendation, withdraw or supersede it according to explicit policy; any new approval belongs to a new recommendation. Optional expiry does not remove these validity checks. For MVP, one decision round per recommendation is enforced in both application logic and the database.

### 3.9 Action execution

An execution record represents the logical execution of an approved action. A separate `ActionExecutionAttempt` table can be added later for retry history.

```java
public class ActionExecution {
    private UUID id;
    private UUID approvalRequestId;
    private UUID recommendationId;
    private String idempotencyKey;
    private ExecutionStatus status;
    private String executorType;
    private String externalOperationReference;
    private String resultSummary;
    private String failureCode;
    private Instant claimedAt;
    private Instant startedAt;
    private Instant completedAt;
    private Instant createdAt;
    private Instant updatedAt;
}

public enum ExecutionStatus {
    PENDING, CLAIMED, RUNNING, SUCCEEDED,
    FAILED, UNKNOWN, CANCELLED
}
```

`UNKNOWN` represents an ambiguous outcome, such as a timeout after a request was sent to an external system. Reconcile external state before deciding whether a retry is safe.

### 3.10 Audit entry

```java
public class AuditEntry {
    private UUID id;
    private UUID incidentId;
    private String actorType; // USER, SYSTEM, AI_COMPONENT
    private String actorId;
    private String action;
    private String entityType;
    private UUID entityId;
    private Map<String, Object> details;
    private Instant occurredAt;
    private String correlationId;
}
```

Audit records should be append-only from the application's perspective. Avoid storing secrets, credentials, or unnecessary raw log content.

## 4. State machines

Incident, assessment, approval, and execution lifecycles are separate. Combining them into one large status enum would create ambiguous states.

### 4.1 Incident lifecycle

```mermaid
stateDiagram-v2
    [*] --> OPEN
    OPEN --> TRIAGING
    TRIAGING --> UNDER_INVESTIGATION
    TRIAGING --> OPEN: More information required
    UNDER_INVESTIGATION --> MITIGATING
    UNDER_INVESTIGATION --> OPEN: Investigation paused
    MITIGATING --> MONITORING
    MITIGATING --> UNDER_INVESTIGATION: Mitigation unsuccessful
    MONITORING --> RESOLVED
    MONITORING --> UNDER_INVESTIGATION: Problem persists
    RESOLVED --> CLOSED
    RESOLVED --> UNDER_INVESTIGATION: Recurrence
    OPEN --> CANCELLED
    CLOSED --> [*]
    CANCELLED --> [*]
```

| State | Meaning |
|---|---|
| `OPEN` | Incident accepted; triage has not started or more information is awaited. |
| `TRIAGING` | Classification, context gathering, and initial analysis are underway. |
| `UNDER_INVESTIGATION` | A human or operational team is investigating. |
| `MITIGATING` | An approved mitigation/remediation is being performed. |
| `MONITORING` | Mitigation was applied and its effect is being observed. |
| `RESOLVED` | Incident appears resolved; confirmation or stabilization may remain. |
| `CLOSED` | Incident formally closed. |
| `CANCELLED` | Incident withdrawn or determined not to be valid. |

Rejecting a recommendation does not make the incident `REJECTED`. The incident remains open or under investigation.

### 4.2 Assessment lifecycle

```mermaid
stateDiagram-v2
    [*] --> REQUESTED
    REQUESTED --> IN_PROGRESS
    IN_PROGRESS --> COMPLETED
    IN_PROGRESS --> NEEDS_MORE_INFORMATION
    IN_PROGRESS --> TECHNICAL_FAILURE
    IN_PROGRESS --> EVALUATION_FAILED
    COMPLETED --> SUPERSEDED
    EVALUATION_FAILED --> SUPERSEDED
    NEEDS_MORE_INFORMATION --> SUPERSEDED
    TECHNICAL_FAILURE --> SUPERSEDED
```

Analysis finishes when context and a schema-valid response are persisted and incident.analyzed is durably queued. Assessment status remains IN_PROGRESS while evaluation is pending; COMPLETED means evaluation passed and its outcome was persisted. A failed evaluation is recorded separately. A new analysis attempt creates a new assessment version. Completion does not resolve the incident.

### 4.3 Approval lifecycle

```mermaid
stateDiagram-v2
    [*] --> PENDING
    PENDING --> APPROVED
    PENDING --> REJECTED
    PENDING --> EXPIRED: Only if expiry configured
    PENDING --> CANCELLED
    APPROVED --> [*]
    REJECTED --> [*]
    EXPIRED --> [*]
    CANCELLED --> [*]
```

Approval decisions should be immutable. A rejected, expired or cancelled request cannot be reopened. If an action needs to be proposed again, create a new recommendation and its own approval request. An approval with no configured expiry remains pending until a decision or cancellation; an approved action can still be blocked if current authorization, evidence or policy no longer permits it.

### 4.4 Execution lifecycle

```mermaid
stateDiagram-v2
    [*] --> PENDING
    PENDING --> CLAIMED
    CLAIMED --> RUNNING
    CLAIMED --> PENDING: Lease expires before start
    RUNNING --> SUCCEEDED
    RUNNING --> FAILED
    RUNNING --> UNKNOWN: Outcome cannot be determined
    UNKNOWN --> SUCCEEDED: Reconciliation confirms success
    UNKNOWN --> FAILED: Reconciliation confirms no success
    FAILED --> PENDING: Retry explicitly allowed
    PENDING --> CANCELLED
```

A lease expiring does not prove an external action did not occur. Reconcile before retrying.

## 5. Processing workflow

### 5.1 Incident intake and asynchronous analysis

The REST endpoint should return quickly rather than hold the HTTP request open while Bedrock performs analysis.

```mermaid
sequenceDiagram
    autonumber
    actor Client
    participant API as Spring Boot API
    participant DB as PostgreSQL
    participant OB as Outbox Publisher
    participant K as Kafka
    participant OR as Triage Orchestrator
    participant AI as Spring AI / Bedrock
    participant EV as Evaluation Service

    Client->>API: POST /api/v1/incidents
    API->>API: Validate request
    API->>DB: Save Incident + Outbox event
    DB-->>API: Commit
    API-->>Client: 202 Accepted + incidentId
    OB->>DB: Read unpublished outbox records
    OB->>K: Publish incident.received
    K->>OR: Consume incident.received
    OR->>DB: Create assessment + analysis-requested outbox
    OB->>K: Publish incident.analysis.requested
    K->>AI: Consume analysis request
    AI->>AI: Retrieve context and invoke model
    AI->>DB: Persist structured assessment + analyzed outbox
    OB->>K: Publish incident.analyzed
    K->>EV: Consume analyzed event
    EV->>DB: Persist evaluation + evaluation-completed outbox
    OB->>K: Publish incident.evaluation.completed
    K->>OR: Consume evaluation outcome and apply routing policy
```

**Transactional outbox rationale:** saving the incident and publishing to Kafka are separate operations. If the database commit succeeds but Kafka publication fails, the incident could otherwise remain unprocessed. The outbox writes the incident and event record in the same database transaction. A publisher retries until the event is sent.

A crash after Kafka publication but before marking the outbox row as published can cause duplicate publication. Consumers must be idempotent.

### 5.2 Human approval and execution

```mermaid
sequenceDiagram
    autonumber
    actor Engineer
    participant API as Approval API
    participant DB as PostgreSQL
    participant K as Kafka
    participant OR as Orchestrator
    participant OB as Outbox Publisher
    participant EX as Action Executor
    participant EXT as Simulated Action Adapter

    OR->>DB: After passed evaluation, save recommendation, approval and outbox
    OB->>K: Publish approval.requested
    Engineer->>API: GET pending approvals
    API-->>Engineer: Action, parameters, evidence, risk
    Engineer->>API: POST approval decision
    API->>DB: Persist decision, audit entry and outbox
    OB->>K: Publish approval.completed
    K->>OR: Consume decision
    alt Approved and valid
        OR->>DB: Create unique logical execution and outbox
        OB->>K: Publish action.execution.requested
        K->>EX: Consume execution request
        EX->>DB: Recheck authorization, hash and optional expiry
        EX->>DB: Atomically claim execution
        EX->>EXT: Execute simulated action using idempotency key
        EXT-->>EX: Result / operation reference
        EX->>DB: Persist outcome and outbox
        OB->>K: Publish action.execution.completed
    else Rejected or invalid
        OR->>DB: Record decision or block; no execution
    end
```

The human approval wait is durable state in PostgreSQL. Never block a Kafka consumer thread waiting for a person.

## 6. PostgreSQL persistence design

### Deployment data placement

Local development uses PostgreSQL and Kafka in a reproducible local environment. In deployed environments, application state, audit records, evaluation results and knowledge data will be hosted in AWS. Amazon RDS for PostgreSQL and Aurora PostgreSQL-Compatible are candidate relational services; PostgreSQL with pgvector remains a candidate for retrieval storage, and Amazon S3 is a candidate for larger evidence and documents. These are options, not final service selections. AWS-hosted storage must have encryption, access control, backups, retention and recovery policies; Kafka hosting (e.g., Amazon MSK) will be reviewed separately. No real operational data is required for the MVP.

The following SQL is a starting point, not a final migration. Lengths, constraints, retention, tenancy, and indexes need review.

### 6.1 Incident

```sql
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
    status VARCHAR(40) NOT NULL,
    assigned_team VARCHAR(255),
    correlation_id VARCHAR(255),
    detected_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    version BIGINT NOT NULL DEFAULT 0
);

CREATE INDEX idx_incident_status_created
    ON incident (status, created_at DESC);

CREATE INDEX idx_incident_correlation_id
    ON incident (correlation_id);

CREATE UNIQUE INDEX uk_incident_source_external_ref
    ON incident (source, external_reference)
    WHERE external_reference IS NOT NULL;
```

Confirm whether an external reference is unique globally or only within an application/tenant; adjust the unique key accordingly.

### 6.2 Evidence references

```sql
CREATE TABLE evidence_reference (
    id UUID PRIMARY KEY,
    incident_id UUID NOT NULL REFERENCES incident(id),
    evidence_type VARCHAR(30) NOT NULL,
    source_system VARCHAR(255),
    resource_reference TEXT NOT NULL,
    description TEXT,
    observed_at TIMESTAMPTZ,
    content_hash VARCHAR(128),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX idx_evidence_incident
    ON evidence_reference (incident_id, observed_at);
```

### 6.3 Assessment and evaluation

```sql
CREATE TABLE triage_assessment (
    id UUID PRIMARY KEY,
    incident_id UUID NOT NULL REFERENCES incident(id),
    version INTEGER NOT NULL,
    status VARCHAR(40) NOT NULL,
    summary TEXT,
    impact_assessment TEXT,
    root_cause_hypothesis TEXT,
    proposed_category VARCHAR(40),
    proposed_severity VARCHAR(20),
    confidence_label VARCHAR(20),
    supporting_evidence JSONB NOT NULL DEFAULT '[]'::jsonb,
    missing_information JSONB NOT NULL DEFAULT '[]'::jsonb,
    model_provider VARCHAR(100),
    model_id VARCHAR(255),
    prompt_version VARCHAR(100),
    started_at TIMESTAMPTZ,
    completed_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uk_assessment_incident_version UNIQUE (incident_id, version)
);

CREATE INDEX idx_assessment_incident_created
    ON triage_assessment (incident_id, created_at DESC);

CREATE TABLE evaluation_result (
    id UUID PRIMARY KEY,
    assessment_id UUID NOT NULL REFERENCES triage_assessment(id),
    passed BOOLEAN NOT NULL,
    overall_status VARCHAR(40) NOT NULL,
    dimension_scores JSONB NOT NULL DEFAULT '{}'::jsonb,
    detected_issues JSONB NOT NULL DEFAULT '[]'::jsonb,
    suggestions JSONB NOT NULL DEFAULT '[]'::jsonb,
    evaluator_version VARCHAR(100) NOT NULL,
    evaluated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX idx_evaluation_assessment
    ON evaluation_result (assessment_id, evaluated_at DESC);
```

### 6.4 Recommendation and approval

```sql
CREATE TABLE recommendation (
    id UUID PRIMARY KEY,
    incident_id UUID NOT NULL REFERENCES incident(id),
    assessment_id UUID NOT NULL REFERENCES triage_assessment(id),
    recommendation_type VARCHAR(30) NOT NULL,
    title VARCHAR(500) NOT NULL,
    rationale TEXT,
    expected_outcome TEXT,
    risk_level VARCHAR(20) NOT NULL,
    approval_required BOOLEAN NOT NULL,
    action_type VARCHAR(100),
    action_parameters JSONB,
    action_hash VARCHAR(128),
    status VARCHAR(40) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX idx_recommendation_incident
    ON recommendation (incident_id, created_at DESC);

CREATE TABLE approval_request (
    id UUID PRIMARY KEY,
    incident_id UUID NOT NULL REFERENCES incident(id),
    assessment_id UUID NOT NULL REFERENCES triage_assessment(id),
    recommendation_id UUID NOT NULL UNIQUE REFERENCES recommendation(id),
    action_type VARCHAR(100) NOT NULL,
    action_parameters JSONB NOT NULL,
    action_hash VARCHAR(128) NOT NULL,
    status VARCHAR(20) NOT NULL,
    requested_by VARCHAR(255) NOT NULL,
    reviewed_by VARCHAR(255),
    rejection_reason VARCHAR(100),
    reviewer_comment TEXT,
    requested_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    expires_at TIMESTAMPTZ, -- NULL means no automatic expiry
    reviewed_at TIMESTAMPTZ,
    version BIGINT NOT NULL DEFAULT 0
);

CREATE INDEX idx_approval_status_requested
    ON approval_request (status, requested_at);
```

### 6.5 Action execution

```sql
CREATE TABLE action_execution (
    id UUID PRIMARY KEY,
    approval_request_id UUID NOT NULL UNIQUE
        REFERENCES approval_request(id),
    recommendation_id UUID NOT NULL REFERENCES recommendation(id),
    idempotency_key VARCHAR(255) NOT NULL,
    status VARCHAR(30) NOT NULL,
    executor_type VARCHAR(100),
    external_operation_reference VARCHAR(500),
    result_summary TEXT,
    failure_code VARCHAR(100),
    claimed_at TIMESTAMPTZ,
    started_at TIMESTAMPTZ,
    completed_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uk_action_execution_idempotency UNIQUE (idempotency_key)
);

CREATE INDEX idx_action_execution_status_updated
    ON action_execution (status, updated_at);
```

This models one logical execution per approval request. If multiple attempts must be recorded, keep this row as the logical execution and add `action_execution_attempt`.

### 6.6 Audit and transactional outbox

```sql
CREATE TABLE audit_entry (
    id UUID PRIMARY KEY,
    incident_id UUID NOT NULL REFERENCES incident(id),
    actor_type VARCHAR(30) NOT NULL,
    actor_id VARCHAR(255),
    action VARCHAR(100) NOT NULL,
    entity_type VARCHAR(100),
    entity_id UUID,
    details JSONB NOT NULL DEFAULT '{}'::jsonb,
    occurred_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    correlation_id VARCHAR(255)
);

CREATE INDEX idx_audit_incident_time
    ON audit_entry (incident_id, occurred_at);

CREATE TABLE outbox_event (
    id UUID PRIMARY KEY,
    aggregate_type VARCHAR(100) NOT NULL,
    aggregate_id UUID NOT NULL,
    event_type VARCHAR(150) NOT NULL,
    payload JSONB NOT NULL,
    occurred_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    published_at TIMESTAMPTZ,
    publish_attempts INTEGER NOT NULL DEFAULT 0,
    last_error TEXT
);

CREATE INDEX idx_outbox_unpublished
    ON outbox_event (occurred_at)
    WHERE published_at IS NULL;
```

The publisher should claim batches safely, for example with row locking and `FOR UPDATE SKIP LOCKED`. A duplicate publication remains possible and must be handled by consumers.

## 7. Kafka event contracts

### 7.1 Common event envelope

```json
{
  "eventId": "b3e12d9a-32e0-4e32-8d32-6e1a6f0f0a01",
  "eventType": "incident.received",
  "eventVersion": 1,
  "occurredAt": "2026-12-29T14:30:00Z",
  "producer": "incident-api",
  "aggregateType": "Incident",
  "aggregateId": "c4e31d55-02aa-4a12-b5b8-2b1b12b7d021",
  "correlationId": "corr-123",
  "causationId": null,
  "payload": {}
}
```

| Field | Purpose |
|---|---|
| `eventId` | Unique event identifier for deduplication. |
| `eventType` | Stable event name. |
| `eventVersion` | Schema version. |
| `occurredAt` | Event creation time. |
| `producer` | Producing module/application. |
| `aggregateType` / `aggregateId` | Domain entity concerned. |
| `correlationId` | Connects workflow events. |
| `causationId` | Identifies the event/command that caused this event. |
| `payload` | Event-specific data. |

Do not put full logs, credentials, access tokens, or large evidence blobs in Kafka. Send IDs and controlled references.

### 7.2 Proposed topics

| Topic | Producer | Consumer | Purpose |
|---|---|---|---|
| `incident.received.v1` | Incident API/outbox | Orchestrator | Incident accepted. |
| `incident.analysis.requested.v1` | Orchestrator | Analysis worker | Start assessment. |
| `incident.analyzed.v1` | Analysis workflow | Evaluation/orchestrator | Assessment generated. |
| `incident.evaluation.completed.v1` | Evaluation | Orchestrator | Evaluation outcome. |
| `approval.requested.v1` | Orchestrator | Notification/approval | Human review required. |
| `approval.completed.v1` | Approval API | Orchestrator | Human decision recorded; only approved decisions can lead to an execution request. |
| `action.execution.requested.v1` | Orchestrator | Executor | Execute approved action. |
| `action.execution.completed.v1` | Executor | Orchestrator | Execution outcome. |
| `incident.dead-letter.v1` | Error handler | Operations | Exhausted processing failures. |

The project owner accepted this topic layout for MVP. Any consolidation, renaming or incompatible schema change requires a subsequent design review.

### 7.3 Example: incident received

```json
{
  "eventId": "b3e12d9a-32e0-4e32-8d32-6e1a6f0f0a01",
  "eventType": "incident.received",
  "eventVersion": 1,
  "occurredAt": "2026-12-29T14:30:00Z",
  "producer": "incident-api",
  "aggregateType": "Incident",
  "aggregateId": "c4e31d55-02aa-4a12-b5b8-2b1b12b7d021",
  "correlationId": "corr-123",
  "causationId": null,
  "payload": {
    "incidentId": "c4e31d55-02aa-4a12-b5b8-2b1b12b7d021",
    "source": "SIMULATOR",
    "applicationName": "payments-api",
    "affectedService": "payment-processing",
    "environment": "QA",
    "detectedAt": "2026-12-29T14:29:30Z",
    "evidenceReferenceIds": ["e9a8c2e1-7c5c-4b5f-aea5-38e77e1c8d51"]
  }
}
```

### 7.4 Example: incident analyzed

```json
{
  "eventId": "3f5b2c73-6c42-4d45-8a8b-0b1c54c57f31",
  "eventType": "incident.analyzed",
  "eventVersion": 1,
  "occurredAt": "2026-12-29T14:31:12Z",
  "producer": "triage-orchestrator",
  "aggregateType": "Incident",
  "aggregateId": "c4e31d55-02aa-4a12-b5b8-2b1b12b7d021",
  "correlationId": "corr-123",
  "causationId": "b3e12d9a-32e0-4e32-8d32-6e1a6f0f0a01",
  "payload": {
    "incidentId": "c4e31d55-02aa-4a12-b5b8-2b1b12b7d021",
    "assessmentId": "f08bd2b8-53a1-4c7f-a22a-7a9dc4f620f2",
    "assessmentVersion": 1,
    "assessmentStatus": "IN_PROGRESS"
  }
}
```

### 7.5 Example: approval completed

```json
{
  "eventId": "b1ccbf23-59a8-4d3f-a34a-ff93f66c39c3",
  "eventType": "approval.completed",
  "eventVersion": 1,
  "occurredAt": "2026-12-29T14:45:00Z",
  "producer": "approval-api",
  "aggregateType": "ApprovalRequest",
  "aggregateId": "6a0dfde8-7a3f-4a9c-90e9-79f2b2b2c3a4",
  "correlationId": "corr-123",
  "causationId": "approval-requested-event-id",
  "payload": {
    "approvalRequestId": "6a0dfde8-7a3f-4a9c-90e9-79f2b2b2c3a4",
    "incidentId": "c4e31d55-02aa-4a12-b5b8-2b1b12b7d021",
    "recommendationId": "c6b75b8e-1ad7-4a6d-8c3e-91e8b8d7a6f2",
    "decision": "APPROVED",
    "reviewedBy": "reviewer-id",
    "reviewedAt": "2026-12-29T14:44:55Z",
    "actionHash": "sha256:canonical-action-hash"
  }
}
```

### 7.6 Keys, ordering, and schema evolution

Recommended Kafka message keys:
- Incident lifecycle: `incidentId`.
- Approval events: `approvalRequestId`.
- Execution events: `approvalRequestId` or `actionExecutionId`.

This preserves ordering for the same key within one partition, not global ordering across topics.

Use JSON Schema from the beginning (agreed). Proposed convention: JSON Schema Draft 2020-12, versioned schema files checked into Git, one envelope-plus-payload schema per event type and version. Validate before publishing and on consumption; malformed messages go to controlled quarantine/dead-letter handling without side effects. Compatibility checks run in CI; optional additions still require compatibility tests, and breaking changes require a new version and migration plan. Registry product/hosting and Java validation library remain open decisions.

Example initial schema for `incident.received.v1` (proposed, to be reviewed and extended to all topics before implementation):

```json
{
  "$schema": "https://json-schema.org/draft/2020-12/schema",
  "title": "incident.received.v1",
  "type": "object",
  "required": [
    "eventId",
    "eventType",
    "eventVersion",
    "occurredAt",
    "producer",
    "aggregateType",
    "aggregateId",
    "correlationId",
    "causationId",
    "payload"
  ],
  "properties": {
    "eventId": {
      "type": "string",
      "format": "uuid"
    },
    "eventType": {
      "const": "incident.received"
    },
    "eventVersion": {
      "const": 1
    },
    "occurredAt": {
      "type": "string",
      "format": "date-time"
    },
    "producer": {
      "type": "string",
      "minLength": 1
    },
    "aggregateType": {
      "const": "Incident"
    },
    "aggregateId": {
      "type": "string",
      "format": "uuid"
    },
    "correlationId": {
      "type": "string",
      "minLength": 1
    },
    "causationId": {
      "type": [
        "string",
        "null"
      ]
    },
    "payload": {
      "type": "object",
      "required": [
        "incidentId",
        "source",
        "environment"
      ],
      "properties": {
        "incidentId": {
          "type": "string",
          "format": "uuid"
        },
        "source": {
          "enum": [
            "MONITORING",
            "ITSM",
            "API",
            "MANUAL",
            "SIMULATOR"
          ]
        },
        "environment": {
          "enum": [
            "DEVELOPMENT",
            "QA",
            "UAT",
            "PRODUCTION",
            "UNKNOWN"
          ]
        },
        "applicationName": {
          "type": "string"
        },
        "affectedService": {
          "type": "string"
        },
        "detectedAt": {
          "type": "string",
          "format": "date-time"
        },
        "evidenceReferenceIds": {
          "type": "array",
          "items": {
            "type": "string",
            "format": "uuid"
          },
          "uniqueItems": true
        }
      }
    }
  }
}
```

Enable format validation explicitly in the selected validator. The application also validates cross-field invariants (e.g. aggregateId equals incidentId) and database ownership; JSON Schema alone does not enforce those.

## 8. REST API design

Endpoints are versioned under `/api/v1`. Security roles and exact DTOs remain to be finalized.

### 8.1 Incident endpoints

| Method | Endpoint | Purpose | Response |
|---|---|---|---|
| `POST` | `/incidents` | Submit incident | `202 Accepted` |
| `GET` | `/incidents/{incidentId}` | Retrieve incident | `200 OK` |
| `GET` | `/incidents` | Search/filter incidents | `200 OK` |
| `POST` | `/incidents/{incidentId}/reanalysis` | Request new assessment | `202 Accepted` |
| `GET` | `/incidents/{incidentId}/assessments` | List assessment versions | `200 OK` |
| `GET` | `/incidents/{incidentId}/recommendations` | List recommendations | `200 OK` |

Example request:

```http
POST /api/v1/incidents
Content-Type: application/json
Idempotency-Key: intake-incident-001
```

```json
{
  "externalReference": "SIM-2026-0001",
  "title": "Payment processing latency increased",
  "description": "Latency has increased and requests are timing out.",
  "source": "SIMULATOR",
  "applicationName": "payments-api",
  "affectedService": "payment-processing",
  "environment": "QA",
  "detectedAt": "2026-12-29T14:29:30Z",
  "evidence": [
    {
      "type": "METRICS",
      "sourceSystem": "simulated-monitor",
      "resourceReference": "metric-set-123",
      "description": "Latency and error-rate snapshot"
    }
  ]
}
```

Example response:

```http
HTTP/1.1 202 Accepted
Location: /api/v1/incidents/c4e31d55-02aa-4a12-b5b8-2b1b12b7d021
```

```json
{
  "incidentId": "c4e31d55-02aa-4a12-b5b8-2b1b12b7d021",
  "status": "OPEN",
  "message": "Incident accepted for asynchronous triage."
}
```

Define intake idempotency semantics: the same key and same body should return the original incident; reuse with a materially different body should return a conflict.

### 8.2 Approval endpoints

| Method | Endpoint | Purpose |
|---|---|---|
| `GET` | `/approvals` | List approvals visible to authenticated reviewer. |
| `GET` | `/approvals/{approvalRequestId}` | Retrieve action and supporting context. |
| `POST` | `/approvals/{approvalRequestId}/decision` | Approve/reject exact action. |

Example decision:

```json
{
  "decision": "REJECTED",
  "reason": "INSUFFICIENT_EVIDENCE",
  "comment": "The current evidence does not establish that restarting the service is safe."
}
```

Suggested rejection reasons: `INCORRECT_DIAGNOSIS`, `UNSAFE_ACTION`, `INSUFFICIENT_EVIDENCE`, `ACTION_NOT_REQUIRED`, `ALREADY_RESOLVED`, `INCORRECT_PARAMETERS`, `POLICY_VIOLATION`, `OTHER`.

The endpoint must authenticate and authorize the reviewer, ensure the request is pending and unexpired if an expiry is configured, persist the decision and audit record, reject conflicting second decisions, and write the event to the outbox in the same transaction. A null expiry is valid in the MVP. Repeated identical decisions may return the recorded result; conflicting decisions must return a conflict. Rejection prevents execution and does not close the incident. A revised recommendation must have a new ID and its own approval.

### 8.3 Execution endpoints

For the MVP, execution should be initiated internally from an approved event, not from a public endpoint that could bypass approval. A read-only endpoint may expose status:

`GET /api/v1/action-executions/{executionId}`

An administrative retry endpoint, if later required, must require a dedicated role, a reason, and reconciliation before retry.

## 9. Evaluation and failure handling

### 9.1 Evaluation layers

**Deterministic checks**
- JSON/schema validation and required fields.
- Enum and evidence-reference validation.
- Evidence belongs to the incident.
- Action type allow-list and parameter validation.
- Policy and permission checks.
- Prohibited-action checks.

**Semantic checks**
- Does the summary address the incident?
- Are hypotheses supported by evidence?
- Are facts distinguished from hypotheses?
- Are missing diagnostics identified?
- Is the action proportionate to the evidence?
- Are there contradictions?

An LLM-as-judge can add a signal, but it is probabilistic and must not be the only safety control.

### 9.2 Failure policy

| Failure | Response |
|---|---|
| Invalid JSON/schema | Reject output; bounded regeneration or technical failure. |
| Missing evidence | `NEEDS_MORE_INFORMATION`; request context or human investigation. |
| Unsupported root-cause claim | Fail semantic evaluation; revise assessment or route to human. |
| Critical policy violation | Block recommendation/action; record and escalate. |
| Bedrock throttling/transient error | Retry with backoff and jitter within a defined budget. |
| Ambiguous model timeout | Record uncertain invocation outcome; avoid uncontrolled repeated calls. |
| Persistent technical failure | Mark technical failure, alert operations, and route to dead-letter handling if applicable. |
| Evaluation retry budget exhausted | Keep failed; never convert failure to pass. |

A failed assessment must not silently produce an executable recommendation. The incident can remain open and proceed through human investigation.

#### Configurable evaluation failure routing (agreed direction)

Proposed application configuration:

```yaml
incident-triage:
  evaluation:
    failure-mode: BLOCK # BLOCK or ROUTE_TO_HUMAN
```

| Failure class | BLOCK | ROUTE_TO_HUMAN |
|---|---|---|
| Non-critical semantic quality failure or missing evidence | Stop automated progression; record failure | Record failure and create a durable human-review task |
| Invalid schema, unauthorized tool, prohibited action, critical integrity/safety violation | Hard block; record and alert | Hard block; record and alert (cannot be overridden) |
| Technical failure (e.g. throttling, timeout) | Bounded technical retries; record exhaustion | Same technical retry policy; after exhaustion, non-critical cases may be routed for manual investigation |

`ROUTE_TO_HUMAN` is not an evaluation pass, action approval or permission to ignore mandatory checks. Human review can request evidence, initiate a new assessment or handle the incident manually. A failed assessment cannot produce an executable action until a new assessment passes the required gates. For MVP, propose a global, environment-overridable setting with conservative default `BLOCK`; scope/default remain subject to review. Persist the effective mode, policy version, failure class and routing decision alongside the evaluation result so replay and audit are reproducible. Unknown configuration values must fail validation at startup.

```mermaid
flowchart TD
    A[Evaluation result] --> B{Mandatory integrity and safety checks pass?}
    B -->|No| C[Hard block and audit]
    B -->|Yes| D{Quality checks pass?}
    D -->|Yes| E[Eligible recommendations and approval]
    D -->|No| F{Effective failure mode}
    F -->|BLOCK| G[Stop automated progression]
    F -->|ROUTE_TO_HUMAN| H[Durable manual review task]
    H --> I[New evidence or new assessment]
    I --> A
```

Manual review is separate from action approval; the exact persistence and REST contract for manual review remain to be designed.

### 9.3 Retry and dead-letter policy

Retries should be bounded, classified by error type, delayed with exponential backoff and jitter, observable, and safe under duplicate delivery. Do not retry permanent validation or policy errors as transient failures.

A dead-letter topic is an operational holding area, not a resolution strategy. Include original event ID/type, consumer, failure classification, attempt count, correlation ID, and sanitized error details. Provide a controlled replay procedure; consumers must remain idempotent.

## 10. Preventing duplicate action execution

Kafka exactly-once features do not guarantee exactly-once effects across PostgreSQL, Bedrock, and arbitrary external systems. The practical target is **effectively-once execution**, using durable state, idempotency, atomic claims, and reconciliation.

### 10.1 Required controls

1. Create one stable logical execution ID for the approved action.
2. Derive a stable idempotency key from that identity.
3. Enforce uniqueness in PostgreSQL.
4. Atomically claim a pending execution before calling the action adapter.
5. Pass the key to the external system if supported.
6. Store the external operation reference and outcome.
7. Reconcile ambiguous outcomes before retrying.
8. Verify approval status, expiry, authorization, and action hash immediately before execution.

Example key:

```text
incident-action:{approvalRequestId}
```

Do not generate a new key for every Kafka delivery.

### 10.2 Atomic claim

```sql
UPDATE action_execution
SET status = 'CLAIMED',
    claimed_at = now(),
    updated_at = now()
WHERE idempotency_key = :idempotencyKey
  AND status = 'PENDING';
```

Proceed only if exactly one row was updated. Zero rows means another worker claimed it or it is no longer pending.

A production implementation needs lease/timeout handling and compare-and-set transitions. A lease expiring does not prove that an external action did not occur.

### 10.3 Crash scenarios

| Crash point | Required behavior |
|---|---|
| Before execution row is created | Redelivery may create it; unique constraints protect duplicates. |
| After row creation, before claim | Another delivery may claim it. |
| After claim, before external call | Recover only after checking lease and state. |
| During external call | Outcome may be ambiguous; reconcile. |
| After external success, before DB update | Query external operation/idempotency record; do not blindly repeat. |
| Duplicate Kafka event | Existing execution record and state prevent a second logical execution. |

If the external target supports neither idempotency nor reliable status queries, a retry cannot be guaranteed safe. Use `UNKNOWN` and require reconciliation or human intervention.

## 11. Security and governance

### 11.1 Trust boundaries

- The LLM is not an authorization service.
- The LLM cannot access arbitrary infrastructure.
- The LLM cannot approve its own recommendation.
- The executor accepts only allow-listed action types and validated parameters.
- Identity and permissions come from application authentication/authorization.
- Evidence references are resolved by controlled least-privilege adapters.

### 11.2 Execution-time approval checks

Validate that:
- Approval is `APPROVED`.
- It has not been cancelled and, if an expiry was configured, it has not expired.
- The reviewer was authorized.
- The action hash matches the approved action.
- Current policy permits the action.
- Recommendation/incident have not been withdrawn or invalidated.
- The existing execution ledger (if any) is in an eligible state and has been atomically claimed by the current worker; no second logical execution may be created.

MVP supports one approval round per recommendation. Any future requirement for multi-person approvals must be modeled explicitly in a later revision; high-risk production actions remain prohibited in the MVP.

### 11.3 Prompt injection and untrusted evidence

Logs, tickets, runbooks, and descriptions are untrusted input and may contain instructions aimed at manipulating the model.

Mitigations:
- Separate system instructions from evidence.
- Treat retrieved text as data, not instructions.
- Restrict tools to narrow, typed operations.
- Validate every model-proposed action in application code.
- Keep secrets out of model context.
- Limit retrieval scope and output size.
- Avoid unnecessary sensitive payload logging.

### 11.4 Sensitive data

Define data classification, redaction, retention, encryption, and access controls before connecting production evidence. Do not send production logs to a model endpoint until organizational data-handling requirements and AWS account/model configuration are approved.

## 12. Observability

Propagate `incidentId`, `assessmentId`, `correlationId`, and event IDs through logs and traces.

| Metric | Purpose |
|---|---|
| `incident_intake_total` | Intake volume. |
| `incident_triage_duration` | End-to-end triage latency. |
| `bedrock_invocations_total` | Model invocation volume/errors. |
| `bedrock_invocation_duration` | Model latency. |
| `assessment_evaluation_pass_rate` | Quality signal; interpret across evaluator versions. |
| `approval_pending_age` | Human-review backlog. |
| `action_execution_total` by status | Execution outcomes. |
| `duplicate_event_total` | Delivery/replay behavior. |
| `outbox_unpublished_count` | Publication backlog. |
| `dead_letter_messages_total` | Failures requiring attention. |

Use structured logs, Micrometer, Spring Boot Actuator, and distributed tracing. Avoid raw incident IDs as metric labels due to high cardinality; keep identifiers in logs and traces.

## 13. Testing strategy

### Unit tests
- Incident validation and state transitions.
- Assessment version generation.
- Evaluation policy gates.
- Recommendation parameter validation.
- Approval expiry and hash verification.
- Rejection behavior.
- Idempotency-key generation.
- Execution state transitions.

### Integration tests
Use Testcontainers where practical for PostgreSQL and Kafka. Test:
- Incident plus outbox atomic persistence.
- Outbox publisher retries.
- Duplicate event consumption.
- Concurrent execution claims.
- Concurrent approval decisions.
- Database unique constraints.
- Dead-letter routing.
- Stale execution claim recovery.

### AI evaluation tests
Build a versioned simulated-incident dataset with expected properties: category/severity ranges, evidence references, unsupported claims to reject, missing information to request, prohibited actions to block, and safe recommendations to route for approval.

Run regression evaluations when prompts or models change.

### End-to-end scenarios
1. Valid incident → assessment passes → recommendation created.
2. Insufficient evidence → more information requested.
3. Invalid model output → evaluation fails → no executable action.
4. Approval granted → simulated action succeeds.
5. Approval rejected → no execution occurs.
6. Duplicate approval event → action is not executed twice.
7. Worker crashes after external call → reconciliation path.
8. Configured approval expires → execution blocked; approval with null expiry does not expire automatically, but all other checks remain active.
9. Action parameters change after approval → hash mismatch blocks execution.
10. Concurrent attempts to create approval requests for one recommendation → at most one persists.
11. Rejection or cancellation → no reopen; a revised action uses a new recommendation.
12. Non-critical evaluation failure in BLOCK mode → no approval/execution; in ROUTE_TO_HUMAN mode → manual review, no execution.
13. Critical failure under either mode → hard block.
14. Event payload fails JSON Schema → quarantined with no domain side effect; valid event examples pass.
15. Every simulated action type → typed parameter validation, authorization and applicable approval/idempotency tests; no real target is called.

## 14. Suggested package structure

Start with a modular Spring Boot application and organize by business capability.

```text
com.example.incidenttriage
├── incident
│   ├── api
│   ├── application
│   ├── domain
│   └── infrastructure
├── assessment
│   ├── application
│   ├── domain
│   └── infrastructure
├── evaluation
│   ├── application
│   ├── domain
│   └── infrastructure
├── recommendation
│   ├── application
│   └── domain
├── approval
│   ├── api
│   ├── application
│   ├── domain
│   └── infrastructure
├── execution
│   ├── application
│   ├── domain
│   └── infrastructure
├── messaging
│   ├── event
│   ├── kafka
│   └── outbox
├── security
└── observability
```

Hide Bedrock/Spring AI behind an application-facing interface such as `IncidentAnalysisGateway`. Domain/application tests can then run without a real model, and the provider can be changed without rewriting domain logic.

## 15. Technical decision register

| ID | Decision | Current direction | Remaining detail |
|---|---|---|---|
| TD-01 | Incident identity | UUID plus source/external reference | Open: uniqueness across applications/tenants |
| TD-02 | Assessment versioning | Append-only analysis versions | Open: triggers and concurrency |
| TD-03 | Confidence | Qualitative label or omit | Open: calibration/necessity |
| TD-04 | Failure routing | Agreed: configurable non-critical failure behavior; critical violations always block | Proposed BLOCK / ROUTE_TO_HUMAN; choose default, scope and review task design |
| TD-05 | Approval policy | Agreed: one round per recommendation | Define exact invalidation and risk policy |
| TD-06 | Approval expiry | Agreed: optional, null allowed | Define optional expiry and cancellation rules |
| TD-07 | Simulated actions | Agreed: all previously discussed action families | Review catalogue, typed schemas, fixtures and effects |
| TD-08 | Execution retries | One logical execution plus attempt history | Open: safe retry rules by action |
| TD-09 | Event schema | Agreed: JSON Schema from the beginning | Choose draft, validator, registry and compatibility rules |
| TD-10 | Kafka topics | Agreed: proposed topic layout suitable | Choose partition counts, retention and hosting |
| TD-11 | Database | Agreed: PostgreSQL schema normalization and AWS-hosted deployed data | Choose AWS services, encryption and backup strategy |
| TD-12 | Tenant boundary | Single logical environment initially proposed | Open: multi-tenancy requirement |

## 16. Proposed implementation sequence

1. **Domain and persistence:** enums, entities, repositories, migrations, state rules, incident intake.
2. **Kafka and outbox:** versioned JSON Schemas, producer/consumer validation, outbox publisher, idempotent consumers, integration tests.
3. **Simulated triage:** deterministic implementation behind `IncidentAnalysisGateway`; prove async workflow without model variability.
4. **Spring AI and Bedrock:** model integration, structured output, prompt versioning, timeouts, invocation tracking.
5. **Evaluation:** deterministic checks first, then semantic evaluators, configurable failure routing and regression dataset.
6. **Recommendations and approvals:** persistence, approval API, authorization, audit, rejection paths.
7. **Simulated execution:** complete agreed action catalogue, allow-listed adapters, idempotency, atomic claims, reconciliation.
8. **Operational hardening:** metrics, tracing, dashboards, dead-letter replay, failure-injection tests.

## 17. Review checklist and decision log

### Confirmed in the first review

- [x] Incident definition accepted.
- [x] Incident lifecycle states accepted without simplification.
- [x] Incident and assessment statuses remain separate.
- [x] Recommendation remains a first-class entity.
- [x] One approval round per recommendation.
- [x] Include all previously discussed simulated diagnostic, escalation and remediation action families.
- [x] Approval expiry not mandatory.
- [x] PostgreSQL normalization accepted as the starting point.
- [x] Deployed data hosted in AWS.
- [x] Kafka topics accepted.
- [x] JSON Schema from the beginning.
- [x] Configurable failure-handling behavior, with mandatory hard safety gates.

### Review next

- [ ] Confirm the proposed simulated-action catalogue, parameter contracts and safety classification.
- [ ] Decide default and scope of the failure mode and manual-review task representation.
- [ ] Select AWS PostgreSQL, evidence and Kafka hosting options during deployment design.
- [ ] Confirm JSON Schema dialect, validator, compatibility rules and registry choice.
- [ ] Determine assessment version creation, incident identity uniqueness and multi-tenancy.
- [ ] Agree on retry and reconciliation rules for each simulated action.
- [ ] Confirm remaining API contracts and SQL constraints before coding.

## 18. Implementation caveats

1. Java classes are conceptual domain models, not complete JPA entities, API DTOs, or mappings.
2. SQL is a proposed starting schema; production migrations need additional constraints, ownership rules, indexes, and retention decisions.
3. JSON event examples are illustrative; Section 7.6 includes one proposed formal schema. The remaining event schemas must be authored, validated, versioned and tested before implementation.
4. Effectively-once execution depends on the external target's idempotency/reconciliation capabilities. Exactly-once effects cannot be guaranteed for an arbitrary non-idempotent target.
5. The model must never grant permissions, approve actions, or bypass application policy.
6. Specific Spring AI, Bedrock, Kafka, and library APIs must be checked against the versions selected before implementation.

---

**End of draft — Version 0.2**

Recommended next review: the simulated action catalogue and evaluation-failure policy, followed by formal event contracts and AWS deployment decisions. Implementation has not started.
