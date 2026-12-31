# Sprint 1 — Technical Handover

**Repository:** `incident-triage-agent`  
**Design source:** `docs/ai_incident_triage_agent_technical_design_v0.2.md`  
**Sprint scope:** Durable incident intake and retrieval foundation  
**Current date:** 31 December 2026

## 1. Executive summary

### 1.1 Sprint 1 objectives

Sprint 1 established a modular Spring Boot foundation for incident intake and retrieval. The implemented scope is limited to:

- Pure incident and evidence domain models.
- Incident lifecycle state transitions.
- PostgreSQL persistence through JPA and Flyway.
- Durable incident intake with database-backed idempotency.
- A transactional outbox record for `incident.received.v1`.
- Versioned JSON Schema validation.
- REST endpoints for intake and incident retrieval/listing.
- PostgreSQL and API Testcontainers coverage.
- Synthetic local infrastructure configuration.

### 1.2 Successfully implemented

- Java 17 Spring Boot application bootstrap.
- Gradle wrapper with Groovy DSL.
- Feature-oriented `incident` and `messaging/outbox` packages.
- Pure domain classes and enums independent of JPA and Spring.
- Guarded incident lifecycle transitions.
- Immutable evidence-reference domain objects.
- PostgreSQL V1 migration for incident and evidence tables.
- PostgreSQL V2 migration for intake idempotency and outbox records.
- PostgreSQL V3 deferred foreign key for intake idempotency incident references.
- Separate JPA entities and domain/JPA mappers.
- Repository port and JPA adapter implementations.
- Transactional incident intake service.
- `ON CONFLICT DO NOTHING` idempotency race handling.
- Canonical request fingerprints, including evidence fields.
- Replay of the original `202 OPEN` acceptance response, independent of the current incident status.
- Draft 2020-12 JSON Schema for `incident.received.v1`.
- Format assertions enabled for UUID and date-time values.
- REST POST/GET/list endpoints.
- Bounded pagination, deterministic sorting, and filters.
- Safe RFC 7807 Problem Details responses.
- Correlation ID propagation and validation.
- Local PostgreSQL and optional Kafka Compose configuration.

### 1.3 Partially implemented or not implemented

- Kafka publication is intentionally not implemented.
- The outbox publisher, retry loop, locking, and `published_at` updates are not implemented.
- Kafka consumers and topics are not started or provisioned by the application.
- No assessment, evaluation, recommendation, approval, execution, audit, or Bedrock implementation exists.
- Authentication and authorization are not implemented.
- Structured log MDC/tracing propagation is not yet implemented.
- AWS deployment and managed-service configuration are not implemented.
- PostgreSQL is available locally on loopback host port 15432, mapped to container port 5432.

### 1.4 Current application capabilities

The application can:

1. Accept a synthetic incident through `POST /api/v1/incidents`.
2. Atomically persist the incident in `OPEN`, evidence references, an idempotency record, and one unpublished outbox row.
3. Replay the same semantic request with the same idempotency key and return the original `202 OPEN` body and Location. The correlation header belongs to the current request.
4. Reject same-key/different-body requests as conflicts.
5. Retrieve an incident by UUID.
6. List incidents by status, source, environment, and detected-time range with bounded pagination.
7. Validate the incident received event envelope against the bundled JSON Schema before database insertion.

It cannot yet perform triage, publish Kafka events, consume Kafka events, execute recommendations, or call Bedrock.

## 2. Technology stack

| Component | Implemented version | Source |
|---|---:|---|
| Java | 17.0.18 | Local Temurin JDK 17 toolchain |
| Spring Boot | 4.2.1 | `build.gradle` |
| Spring Dependency Management | 1.1.7 | `build.gradle` |
| Gradle wrapper | 9.9.4 | `gradle-wrapper.properties` |
| Hibernate ORM | 7.4.18.Final | Resolved runtime |
| Flyway | 12.11.0 | Spring Boot dependency management |
| PostgreSQL | 18.7 | Compose and Testcontainers |
| PostgreSQL JDBC | 42.7.15 | Resolved runtime |
| Apache Kafka | 4.4.0 | Compose image, not application dependency |
| KRaft | Combined broker/controller development mode | `compose.yaml` |
| Docker Engine | 29.10.2 | Local environment |
| Docker Compose | v5.8.1 | Local environment |
| Testcontainers PostgreSQL | 2.0.5 | Test dependency management |
| Testcontainers JUnit Jupiter | 2.0.5 | Test dependency management |
| NetworkNT JSON Schema Validator | 3.0.9 | Draft 2020-12 support |
| Jackson 3 | 3.1.9 | Resolved runtime |

Spring AI and Bedrock are not dependencies in Sprint 1. Kafka application dependencies are not present.

## 3. Project structure

```text
src/main/java/com/amltech/incidenttriage
├── IncidentTriageAgentApplication.java
├── incident
│   ├── api
│   │   ├── IncidentController.java
│   │   ├── IncidentIntakeRequest.java
│   │   ├── EvidenceRequest.java
│   │   ├── IncidentResponse.java
│   │   ├── IncidentPageResponse.java
│   │   ├── IncidentApiMapper.java
│   │   ├── CorrelationIdFilter.java
│   │   └── IncidentProblemHandler.java
│   ├── application
│   │   ├── IncidentIntakeService.java
│   │   ├── IncidentIntakeCommand.java
│   │   ├── IncidentIntakeResult.java
│   │   ├── IncidentIntakeCanonicalizer.java
│   │   ├── IncidentReceivedEventSchemaValidator.java
│   │   └── IncidentRepository.java
│   ├── domain
│   │   ├── Incident.java
│   │   ├── EvidenceReference.java
│   │   └── enums and provenance types
│   └── infrastructure
│       ├── clock
│       │   └── ClockConfiguration.java
│       └── persistence
│           ├── IncidentEntity.java
│           ├── EvidenceReferenceEntity.java
│           ├── IncidentMapper.java
│           ├── EvidenceReferenceMapper.java
│           ├── IncidentJpaRepository.java
│           ├── EvidenceReferenceJpaRepository.java
│           ├── IncidentRepositoryAdapter.java
│           ├── JdbcIntakeIdempotencyRepository.java
│           └── JdbcOutboxRepository.java
└── messaging/outbox
    └── OutboxRepository.java

src/main/resources
├── application.properties
├── application-local.properties
├── db/migration/V1__create_incidents_and_evidence.sql
├── db/migration/V2__add_intake_idempotency_and_outbox.sql
├── db/migration/V3__defer_intake_idempotency_incident_fk.sql
└── schemas/incident.received.v1.schema.json

src/test/java/com/amltech/incidenttriage
├── IncidentTriageAgentApplicationTests.java
├── PostgresContextSmokeTest.java
├── incident/api
├── incident/application
├── incident/domain
└── incident/infrastructure/persistence
```

The application is a modular monolith package-by-feature. JPA entities live in infrastructure and domain classes remain free of persistence annotations.

## 4. Domain model

### 4.1 Implemented concepts

#### Incident

The `Incident` aggregate includes:

- UUID ID.
- External reference.
- Title and description.
- Source and application/service context.
- Environment.
- Category, severity, priority.
- Separate provenance fields for category, severity, and priority.
- Lifecycle status.
- Detected, created, and updated timestamps.
- Assigned team and correlation ID.
- Evidence references owned by the aggregate.

`Incident` starts in `OPEN`.

#### EvidenceReference

`EvidenceReference` contains:

- UUID ID.
- Parent incident UUID.
- Evidence type.
- Source system.
- Opaque resource reference.
- Description.
- Observed timestamp.
- Content hash.
- Created timestamp.

It is an immutable domain object and is not a URL fetch abstraction.

### 4.2 Exact lifecycle edges

```mermaid
stateDiagram-v2
    [*] --> OPEN
    OPEN --> TRIAGING
    OPEN --> CANCELLED
    TRIAGING --> UNDER_INVESTIGATION
    TRIAGING --> OPEN
    UNDER_INVESTIGATION --> MITIGATING
    UNDER_INVESTIGATION --> OPEN
    MITIGATING --> MONITORING
    MITIGATING --> UNDER_INVESTIGATION
    MONITORING --> RESOLVED
    MONITORING --> UNDER_INVESTIGATION
    RESOLVED --> CLOSED
    RESOLVED --> UNDER_INVESTIGATION
    CLOSED --> [*]
    CANCELLED --> [*]
```

Named operations enforce transitions in `Incident`. There is no public status setter.

### 4.3 Domain versus persistence

This is a deliberate split:

- `Incident` and `EvidenceReference` hold business invariants and lifecycle behavior.
- `IncidentEntity` and `EvidenceReferenceEntity` hold JPA mappings and optimistic-lock metadata.
- Mappers translate in both directions.

The trade-off is additional mapper code, but domain tests remain independent of Hibernate and PostgreSQL.

## 5. Database and persistence

### 5.1 Flyway migrations

#### V1 — incident and evidence

Creates:

- `incident`.
- `evidence_reference`.
- UUID primary keys.
- Enum and length CHECK constraints.
- Partial uniqueness on `(source, external_reference)` when a reference is present.
- Status/created, correlation, and evidence incident/observed indexes.
- `version` for JPA optimistic locking.
- TIMESTAMPTZ timestamps.
- Three classification-provenance columns.

#### V2 — intake and outbox

Creates:

- `intake_idempotency_record`.
- `outbox_event`.
- SHA-256 fingerprint format constraint.
- Composite primary key `(scope, idempotency_key)`.
- Partial index for unpublished outbox events.

### 5.2 Optimistic locking

`IncidentEntity.version` is annotated with `@Version`. JPA detects stale writes and prevents an older entity from overwriting a newer incident update. It protects concurrent incident state changes but does not prevent duplicate intake; that requires the idempotency key and external-reference constraints.

### 5.3 Repository behavior

- `IncidentRepository` is the domain-facing persistence port.
- `IncidentRepositoryAdapter` coordinates JPA repositories and evidence loading.
- `IncidentJpaRepository` provides CRUD and paginated status queries.
- `EvidenceReferenceJpaRepository` provides incident-scoped evidence queries.
- Search uses JPA Specifications and explicit predicates.
- Search evidence is batch-loaded for the page before domain mapping, avoiding one query per incident in the paginated path.

### 5.4 ER model

```mermaid
erDiagram
    INCIDENT ||--o{ EVIDENCE_REFERENCE : has
    INCIDENT ||--o{ INTAKE_IDEMPOTENCY_RECORD : replayed_by
    INCIDENT ||--o{ OUTBOX_EVENT : emits

    INCIDENT {
        uuid id PK
        varchar external_reference
        varchar title
        varchar source
        varchar status
        varchar correlation_id
        timestamptz created_at
        bigint version
    }

    EVIDENCE_REFERENCE {
        uuid id PK
        uuid incident_id FK
        varchar evidence_type
        text resource_reference
        timestamptz observed_at
    }

    INTAKE_IDEMPOTENCY_RECORD {
        varchar scope PK
        varchar idempotency_key PK
        char request_fingerprint
        uuid incident_id
        uuid event_id
    }

    OUTBOX_EVENT {
        uuid id PK
        varchar aggregate_type
        uuid aggregate_id
        varchar event_type
        jsonb payload
        timestamptz published_at
        integer publish_attempts
    }
```

V3 adds a DEFERRABLE INITIALLY DEFERRED foreign key from `intake_idempotency_record.incident_id` to `incident.id`. This permits the idempotency insert to precede incident persistence within the same transaction while deferring constraint validation until commit. `outbox_event.aggregate_id` remains generic and has no incident-specific foreign key.

## 6. Incident ingestion

### 6.1 Processing flow

```mermaid
sequenceDiagram
    autonumber
    actor Client
    participant API as REST Controller
    participant Intake as Intake Service
    participant DB as PostgreSQL
    participant JPA as Incident Repository
    participant OB as Outbox Repository

    Client->>API: POST /api/v1/incidents with Idempotency-Key
    API->>API: Validate DTO and correlation ID
    API->>Intake: Map request and invoke accept()
    Intake->>Intake: Canonicalize fingerprint
    Intake->>Intake: Generate incident, event and evidence IDs
    Intake->>Intake: Build and validate incident.received envelope
    Intake->>DB: Insert idempotency record with ON CONFLICT
    alt Existing key
        Intake->>DB: Read fingerprint and incident ID
        alt Fingerprint differs
            Intake-->>API: Conflict
        else Same fingerprint
            Intake->>DB: Verify the referenced incident exists
            Intake-->>API: Original 202 OPEN acceptance
        end
    else Winning key
        Intake->>JPA: Save incident and evidence
        JPA->>DB: Insert aggregate and evidence rows
        Intake->>OB: Insert unpublished outbox row
        OB->>DB: Insert JSONB payload
        DB-->>Intake: Commit
        Intake-->>API: 202 OPEN result
    end
```

### 6.2 Transaction and idempotency

`IncidentIntakeService.accept()` is `@Transactional`. The transaction validates the event before inserts, attempts the idempotency insert, persists incident/evidence, and inserts the outbox row. A failure in any write rolls back the whole transaction.

Concurrent duplicates use PostgreSQL `ON CONFLICT DO NOTHING` on `(scope, idempotency_key)`. Losing requests read the winner and compare the request fingerprint. The in-memory canonicalizer is not used as the authority.

### 6.3 Rollback behavior

PostgreSQL tests force failures at the incident, evidence, and outbox inserts and verify rollback. Coverage does not yet force failures after every individual write or at every flush/commit boundary.

## 7. Transactional outbox

### 7.1 Table structure

`outbox_event` contains:

- UUID ID.
- Aggregate type and ID.
- Event type.
- JSONB payload.
- Occurred timestamp.
- Published timestamp.
- Publish attempt count.
- Last error text.

An unpublished record has `published_at = NULL`.

### 7.2 Java classes

- `OutboxRepository` defines the insert contract.
- `JdbcOutboxRepository` performs JDBC JSONB insertion.
- `IncidentIntakeService` creates and inserts the row.
- No publisher or publisher scheduler exists.

### 7.3 Event generation

Each winning intake generates:

- One incident UUID.
- One event UUID.
- One UUID per evidence reference.
- One occurred timestamp.
- A stable envelope JSON string.

The envelope uses:

- `eventType`: `incident.received`.
- `eventVersion`: `1`.
- `producer`: `incident-api`.
- `aggregateType`: `Incident`.
- `aggregateId`: incident UUID.
- `correlationId`: caller or generated header.
- `causationId`: `null`.

### 7.4 Synthetic persisted example

```json
{
  "eventId": "b3e12d9a-32e0-4e32-8d32-6e1a6f0f0a01",
  "eventType": "incident.received",
  "eventVersion": 1,
  "occurredAt": "2026-12-31T10:00:00Z",
  "producer": "incident-api",
  "aggregateType": "Incident",
  "aggregateId": "c4e31d55-02aa-4a12-b5b8-2b1b12b7d021",
  "correlationId": "corr-api-1",
  "causationId": null,
  "payload": {
    "incidentId": "c4e31d55-02aa-4a12-b5b8-2b1b12b7d021",
    "source": "SIMULATOR",
    "environment": "QA",
    "applicationName": "payments-api",
    "affectedService": "payment-processing",
    "detectedAt": "2026-12-31T09:59:00Z",
    "evidenceReferenceIds": [
      "e9a8c2e1-7c5c-4b5f-aea5-38e77e1c8d51"
    ]
  }
}
```

This row is durable but unpublished. Sprint 1 does not send it to Kafka.

## 8. Kafka infrastructure

### 8.1 Compose configuration

Kafka is configured in `compose.yaml` behind the `kafka` profile:

- Apache Kafka 4.4.0.
- Single combined broker/controller node.
- KRaft mode.
- Internal listener `kafka:19092`.
- Host listener `localhost:9092`.
- Internal controller listener `9093`.
- No authentication.
- Named `kafka_data` volume.
- Development-only broker.

### 8.2 Current integration status

- Kafka application dependency: none.
- Kafka producer: none.
- Kafka consumer: none.
- Topic provisioning: none.
- Schema registry: none.
- Outbox publisher: none.
- Kafka delivery: none.

Compose configuration validates, but Compose smoke startup was not possible because native PostgreSQL already owned `127.0.0.1:5432`.

## 9. REST API

### 9.1 Endpoints

| Method | Endpoint | Purpose |
|---|---|---|
| POST | `/api/v1/incidents` | Atomically accept an incident |
| GET | `/api/v1/incidents/{incidentId}` | Retrieve one incident |
| GET | `/api/v1/incidents` | Paginated/filterable incident list |

### 9.2 POST contract

Requires `Idempotency-Key`.

Returns `202 Accepted` with:

```json
{
  "incidentId": "UUID",
  "status": "OPEN",
  "message": "Incident accepted for asynchronous triage."
}
```

It includes:

- `Location: /api/v1/incidents/{incidentId}`.
- `X-Correlation-ID` generated or propagated.

### 9.3 Validation

- Title required and maximum 500 characters.
- Source required.
- External reference maximum 255 characters.
- Application/affected service maximum 255 characters.
- Evidence resource reference required.
- Evidence array maximum 100 items.
- Invalid enums are rejected.
- Caller cannot set status or internal IDs.

### 9.4 Pagination and filtering

- Default page: `0`.
- Default size: `20`.
- Maximum size: `100`.
- Sort: `createdAt DESC, id ASC`.
- Filters: status, source, environment, detectedAtFrom, detectedAtTo.

### 9.5 Problem Details

The API uses centralized sanitized Problem Details:

- `400` malformed input, invalid UUID, invalid enum, invalid range, invalid correlation ID.
- `404` unknown incident.
- `409` idempotency fingerprint conflict or external-reference conflict.

Stack traces and SQL details are not returned.

### 9.6 Authentication and authorization

No authentication or authorization is implemented. The local-only profile assumes loopback access and synthetic data. It is not deployable security.

## 10. Event contracts

### 10.1 Existing event

Only `incident.received.v1` is defined.

The resource is:

`src/main/resources/schemas/incident.received.v1.schema.json`

It uses JSON Schema Draft 2020-12 and format assertions are enabled by `IncidentReceivedEventSchemaValidator`.

### 10.2 Valid event shape

The valid shape contains envelope metadata plus an incident payload with:

- Incident UUID.
- Source enum.
- Environment enum.
- Optional application/service values.
- Optional detected timestamp.
- Evidence UUID list.

### 10.3 Invalid validation cases

Tests cover:

- Invalid event version.
- Missing required correlation ID.
- Malformed event or payload UUID.
- Valid sample acceptance.

### 10.4 Known contract limitations

- Typed event envelopes and payload records serialize through Jackson 3; JSON Schema remains a separate validation boundary.
- JSON Schema rejects exact duplicate evidence ID strings; mixed-case representations of the same UUID remain accepted.
- Parsed JSON validation checks aggregate and payload incident IDs; schema validation checks event type, version, aggregate type, and UUID/date-time formats.
- The schema accepts any non-null causation string; the intake factory emits null.
- No registry or compatibility CI is implemented.

## 11. Testing

### 11.1 Executed test suite

Commands executed:

- `./gradlew.bat clean build --console=plain`
- Full VS Code test discovery/run.

Historical aggregate result for that handover run:

- **123 tests**.
- **0 skipped**.
- **0 failures**.
- **0 errors**.

A later clean-build XML report contained 130 tests with no failures, errors, or skips, before the compatibility characterization tests were added.

### 11.2 Suite breakdown

| Suite | Tests |
|---|---:|
| Incident API integration | 5 |
| Incident controller | 6 |
| Canonicalizer | 1 |
| Typed event factory | 1 |
| Intake service | 8 |
| Event schema | 6 |
| Evidence domain | 4 |
| Lifecycle | 78 |
| Incident domain | 8 |
| Incident persistence | 4 |
| Application bootstrap | 1 |
| PostgreSQL context smoke | 1 |

### 11.3 Coverage areas

- Lifecycle allowed/disallowed transitions.
- Domain required fields and UNKNOWN defaults.
- Evidence ownership and constraints.
- PostgreSQL migrations and JPA round-trip.
- External-reference uniqueness.
- Optimistic-lock rejection.
- Intake replay and conflict.
- Concurrent duplicate intake.
- Schema valid/invalid cases.
- REST success, replay, conflict, GET, list, and 404 behavior.

### 11.4 Remaining test gaps

- Forced rollback after a failure in each individual transactional write.
- Evidence reordering and whitespace normalization interactions beyond the covered cases; existing fingerprint compatibility requires a decision before changing the algorithm.
- Invalid control characters and long correlation headers.
- Kafka delivery and consumer deduplication.
- Outbox retry/publisher status transitions.
- Dead-letter replay and quarantine.
- Authorization and approval behavior.
- Crash/reconciliation scenarios.

## 12. Architecture decisions

| Decision | Rationale | Alternative | Consequence |
|---|---|---|---|
| PostgreSQL is source of truth | Durable system state survives process and broker failures | Kafka or memory as state | Kafka remains a transport only |
| Separate domain and JPA models | Protects lifecycle invariants and testability | JPA-annotated domain | Requires explicit mapping code |
| One modular application | Sprint 1 scope is intentionally small | Microservices | Easier local deployment and refactoring |
| Local, synthetic PostgreSQL | Real SQL behavior without production data | H2 | Docker/Testcontainers required |
| Transactional outbox | Atomic incident/work-state persistence | Direct Kafka publication | Requires a future publisher |
| JSON Schema from beginning | Stable event contracts and format validation | Schemaless JSON | Additional validator dependency |
| One idempotency key scope | Local MVP uses `LOCAL` scope | Tenant/caller scope | Must evolve before multi-tenant use |
| Optional approval expiry | NULL means no automatic expiry in MVP | Mandatory expiry | Execution checks still enforce approval validity |
| Loopback-only local server | Safety for unauthenticated Sprint 1 | Public local server | Authentication remains a deployment prerequisite |

## 13. Deviations and technical debt

### 13.1 Known limitations

- No Kafka publisher or consumer.
- No outbox scheduler or retry.
- No audit table implementation.
- No assessment/evaluation/recommendation/approval/execution tables.
- No authentication or authorization.
- No structured MDC/tracing propagation.
- No AWS deployment or managed PostgreSQL/Kafka configuration.
- Local `POSTGRES_PASSWORD=local-only-change-me` is only a synthetic local value.
- A native/local PostgreSQL listener occupied port 5432; Compose now uses loopback host port 15432.

### 13.2 Technical debt

- Typed incident envelope serialization is implemented; future event types should reuse the generic envelope and dedicated payload records.
- Filter evidence loading should include deterministic observed-time ordering.
- Existing validation accepts mixed-case duplicate evidence UUIDs and arbitrary non-null causation strings; any tightening requires historical compatibility review.
- Evidence sorting precedes whitespace normalization, so equivalent evidence can produce different fingerprints. Existing fingerprints require a compatibility policy before an algorithm change.
- Idempotency scope is fixed to `LOCAL` and must become caller/tenant-aware.
- `IncidentRepository` exposes convenience methods no REST search path needs.
- Open-in-view is disabled in `application.properties`; repository transactions and explicit evidence loading provide the required mappings.
- No outbox lease/claim fields exist beyond publish attempt and timestamp columns.
- README and local profile need deployment-specific review.

### 13.3 Safety concerns

- REST endpoints are unauthenticated.
- The app is loopback-bound only in the local profile.
- Evidence resource references are opaque but not securely resolved by a controlled integration yet.
- There is no audit entry implementation for human or system decisions.
- No Bedrock data-handling or secret policy is implemented.

## 14. Sprint 2 readiness

### 14.1 Ready foundations

Sprint 2 can build on:

- V1/V2/V3 migrations.
- Incident domain lifecycle.
- Outbox table and insert repository.
- Idempotency record and replay behavior.
- Versioned incident received JSON Schema.
- REST intake/list foundation.
- PostgreSQL Testcontainers infrastructure.

### 14.2 Required Sprint 2 work

1. Implement transactional outbox publisher.
2. Add Kafka dependencies and configuration.
3. Publish `incident.received.v1` with event ID and correlation/causation fields.
4. Implement Kafka producer retry classification and bounded retries.
5. Atomically or safely claim outbox rows.
6. Update `published_at`, `publish_attempts`, and `last_error`.
7. Implement consumer-side event deduplication.
8. Validate incoming events against JSON Schema before side effects.
9. Implement triage orchestrator and assessment persistence.
10. Add Spring AI and Bedrock behind `IncidentAnalysisGateway`.
11. Implement evaluation and deterministic hard gates.
12. Add audit and structured observability fields.
13. Implement dead-letter replay and quarantine.
14. Define authentication/authorization before approval endpoints.

### 14.3 Preconditions

Before Sprint 2 implementation:

- Confirm an external resource reference uniqueness namespace.
- Decide idempotency scope expansion beyond `LOCAL`.
- Confirm partition, retention, and hosting choices for Kafka.
- Decide the JSON Schema registry and compatibility process.
- Resolve `X-Correlation-ID` propagation into logs and tracing.
- Preserve the approved original-response replay semantics and per-request correlation header.
- Reuse the existing Jackson 3 typed event envelope and payload records.
- Confirm a publication strategy that cannot lose rows or publish duplicates incorrectly.

### 14.4 Sprint 2 readiness assessment

The project is technically ready for Sprint 2 **only as an outbox/Kafka foundation**. Core ingestion, persistence, REST, and tests are present. Publisher, consumer, triage, evaluation, approval, execution, and security work remain.

No Bedrock or real Kafka integration has been started. The implementation should not be described as an end-to-end asynchronous triage agent until the publisher and orchestrator are implemented and verified.
