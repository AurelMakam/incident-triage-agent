# AI Incident Triage Agent — Sprint 1 IDE Prompt Pack

**Reference:** Technical Design Document v0.2  
**Goal:** Durable incident ingestion and retrieval in an independently testable Spring Boot application.  
**Workflow:** One prompt at a time; review plans and code before allowing the next task.

## 0. Prepare your workspace

Create or open the Git repository `ai-incident-triage-agent` in your local IDE. Place the approved technical design document in `docs/ai_incident_triage_agent_technical_design_v0.2.md`. You may also copy this prompt pack into `docs/`. Use synthetic data only. On Windows, open a PowerShell terminal and inspect:

```powershell
java -version
git --version
docker version
docker compose version
```

A Java 21 JDK, working Docker engine (with Linux containers) and Git are prerequisites. A globally installed Gradle is not required once the wrapper exists. If something is missing, ask the coding agent to explain installation options, then install it yourself. No AWS credentials are needed.

### Sprint boundary

- In: Java 21, modular Spring Boot, Gradle wrapper, PostgreSQL, Flyway, Spring Data JPA, REST, validation, local Kafka infrastructure, incident lifecycle, evidence, intake idempotency, durable initial event, tests, Actuator.
- Out: Kafka producers/consumers, outbox polling/retries, triage orchestration, assessment persistence, Spring AI calls, Bedrock, RAG, evaluations, human approval, action execution, AWS deployment, frontend.
- An accepted incident starts OPEN. Because the agreed POST contract promises asynchronous processing, this sprint includes the minimal transactional outbox write and a JSON Schema for the intake event. Actual publication begins in Sprint 2. This sequencing refinement avoids accepting incidents without a durable work item. Do not claim that analysis is running.
- Proposed choices to review: Java 21, Gradle Groovy DSL (or Kotlin DSL if preferred), single deployable project, separate domain and JPA models, Flyway, PostgreSQL containers, Kafka in single-node KRaft development mode, no multitenancy yet, and explicit API idempotency key. These choices do not change the agreed v0.2 design without approval.

## Prompt 0 — Establish project instructions and review decisions (read-only first)

```text
Act as my senior Java/Spring Boot technical mentor and pair programmer. I am an experienced Java/Python backend developer with production support and data engineering experience, learning enterprise agentic AI. My aim is to understand each architectural decision rather than generate an entire application automatically.

Read docs/ai_incident_triage_agent_technical_design_v0.2.md completely, especially Sections 3.3–3.4, 4.1, 5.1, 6.1–6.2, 6.6, 7, 8.1, 13–16. This document is the source of truth. Inspect the current repository and development environment without modifying files.

Summarize the approved design, proposed Sprint 1 scope, existing files, and prerequisites. Identify conflicts or unresolved decisions, including:
- Java 21 and a supported Spring Boot release compatible with the intended future Spring AI version; propose exact pinned versions after checking official compatibility documentation.
- Gradle wrapper version and DSL; dependency management.
- Project name, group ID and package structure; modular monolith, package by feature.
- Pure domain model versus JPA-annotated entities; explain mapping costs.
- PostgreSQL version, Flyway and Testcontainers compatibility.
- Local Kafka version, KRaft development setup and listener strategy.
- External reference uniqueness scope, required fields, provenance of submitted classifications, intake idempotency semantics and local security boundary.
- Minimal initial outbox insert in Sprint 1 versus publishing in Sprint 2.

For each, explain recommendation, alternatives, trade-offs and testing implications. Provide a proposed sprint implementation plan and file list. Do not edit code. Ask me to approve decisions before generating anything. Never change the agreed design silently.

After I approve, propose a concise repository instruction file (AGENTS.md or the IDE's supported equivalent) that records these rules: read the approved design before coding, do not introduce dependencies without justification, propose plan and files before edits, wait for approval, avoid unrelated changes, implement tests, report exact commands/results and failures, never commit or push without my instruction, never expose secrets, and stop after the current task.
```

**Review before proceeding:** Approve exact Gradle/Boot/JDK versions and DSL, package name, database versions, local-only security approach, and initial identity/idempotency scope. Do not copy version numbers blindly; record official references and compatibility rationale.

## Prompt 1 — US-001: Bootstrap Spring Boot

```text
Read the approved design and repository instructions. Implement ONLY Spring Boot project initialization using the already approved versions and DSL. First propose the changes and wait for my approval.

Use Java 21 toolchains, Gradle wrapper (Windows and Unix scripts), a single Spring Boot executable module, and feature-oriented packages. Start with the incident module and add other packages only as implemented; no empty microservices or multi-module Gradle layout. Explain the role of Spring Boot's dependency management and why we should not pin managed transitive dependencies independently.

Add the minimum necessary starters/libraries for web MVC, validation, Spring Data JPA, PostgreSQL runtime driver, Flyway (including PostgreSQL support where needed), Actuator, Spring Boot testing, and appropriate Testcontainers test dependencies. If adding Spring Security now, use an explicitly agreed local-only policy and explain it; never use a blanket permit-all in a deployable profile. Defer AI and Kafka application dependencies until their implementation requires them.

Create the application entry point, settings/build files, .gitignore, and minimal README. Configure a clean test strategy: a no-database smoke/unit test at bootstrap plus a real application context smoke test once PostgreSQL is available. Do not make H2 or disabled migrations a substitute for the real database. Keep secrets out of committed configuration.

Run the Gradle wrapper version check and build/test commands as appropriate. On Windows use .\gradlew.bat; provide Unix alternatives. If a full context cannot start before the next infrastructure task, state why and do not claim success. Show the exact files changed, dependency rationale and actual test output. Stop for review.
```

**Acceptance:** Wrapper works on Java 21; project compiles; dependency versions are reproducible; no AI or real AWS calls; no unapproved dependencies.

## Prompt 2 — US-002: Local infrastructure and application configuration

```text
Review the existing project. Implement ONLY local infrastructure and configuration; present a plan and wait for approval.

Create compose.yaml with pinned, compatible PostgreSQL and single-node Kafka KRaft images for local development. Configure named volumes, health checks, explicit container ports, host access through loopback, and appropriate Kafka advertised listeners for clients on the host versus within the Docker network. Do not claim this single broker is production-ready. Propose whether Kafka is optional via a Compose profile until Sprint 2, so database-only tests can run independently. Do not add Kafka producers, consumers, topic provisioning or schema registry now.

Create .env.example containing synthetic local defaults or placeholders and ensure .env is ignored. Configure Spring Boot datasource and Flyway with environment variables (local profile only for development defaults); use Hibernate schema validation rather than automatic schema creation. No secrets in logs. For any deployable profile, require appropriate credentials/authentication and keep management endpoints restricted. Bind local application to loopback for this unauthenticated development phase, or implement the previously approved security configuration. No real incident data and no AWS deployment.

Explain the Docker networking/listener choices, data persistence, container health, profile selection, and cost of running local infrastructure. Run docker compose config (without exposing credentials), docker compose up -d for PostgreSQL and optionally Kafka, verify health and connectivity, and document how to stop containers without deleting volumes. Never delete persisted data without my explicit approval.

Add a PostgreSQL-backed context test when the initial migration is available; if no migrations exist yet, explain which verification awaits US-004. Report actual results and stop.
```

**Acceptance:** Repeatable local startup, database reachable, Kafka reachable when enabled, no public service exposure or committed credentials.

## Prompt 3 — US-003: Incident domain and state transitions

```text
Implement only the incident domain and associated pure unit tests. Read v0.2 Sections 3.3, 3.4 and 4.1. First present the model, invariants, proposed class signatures and allowed transition table. Wait for my review.

Implement Incident with UUID, externalReference, title, description, source, applicationName, affectedService, environment, category, severity, priority, status, detectedAt, createdAt, updatedAt, assignedTeam, correlationId. Implement EvidenceReference and EvidenceType from the design. Preserve the approved enum names exactly: Environment DEVELOPMENT/QA/UAT/PRODUCTION/UNKNOWN; IncidentSeverity SEV1–SEV4/UNKNOWN; IncidentPriority P1–P4/UNKNOWN; IncidentCategory APPLICATION/DATABASE/INFRASTRUCTURE/NETWORK/SECURITY/DATA_PIPELINE/INTEGRATION/UNKNOWN; IncidentSource MONITORING/ITSM/API/MANUAL/SIMULATOR. Evidence types LOGS/METRICS/TRACE/ALERT/DEPLOYMENT/CONFIGURATION/RUNBOOK/TICKET/OTHER.

Incident starts OPEN; use UNKNOWN for unspecified classifications. Preserve source/human supplied values and provenance as agreed; never confuse AI proposals with confirmed values. Define required fields and maximum lengths aligned with the proposed SQL; ask me before adding mandatory requirements beyond the documented contract. Inject Clock or pass timestamps explicitly for reproducible tests; use Instant and UUID.

Implement named domain operations or a single guarded transition method with no arbitrary public status setter. Exact transitions:
OPEN -> TRIAGING, CANCELLED;
TRIAGING -> UNDER_INVESTIGATION, OPEN;
UNDER_INVESTIGATION -> MITIGATING, OPEN;
MITIGATING -> MONITORING, UNDER_INVESTIGATION;
MONITORING -> RESOLVED, UNDER_INVESTIGATION;
RESOLVED -> CLOSED, UNDER_INVESTIGATION;
CLOSED and CANCELLED terminal.
No REJECTED incident status. Do not introduce assessment or approval models yet. Evidence references are opaque identifiers, not URLs to fetch.

Write parameterized unit tests covering every allowed edge and disallowed pair, terminal states, initial state, required fields, UNKNOWN defaults and timestamps. Explain aggregate ownership and where invariants belong. No controller, JPA infrastructure or AI logic in the domain if the separate mapping approach was approved. Run tests and stop.
```

**Acceptance:** All lifecycle edges explicitly tested; pure domain independent of AWS/Kafka; invalid transitions rejected.

## Prompt 4 — US-004: Persistence and migrations

```text
Read Sections 6.1–6.2 of the design and inspect the domain. Implement PostgreSQL persistence with Flyway and the approved domain/JPA mapping approach. Propose schema, mappings, transactions, repository interfaces and tests first; wait for approval.

Create an initial versioned SQL migration for incident and evidence_reference. Preserve UUID PKs, TIMESTAMPTZ timestamps, enum string storage, foreign key, incident status/created index, correlation index, and evidence incident/observed index. Add agreed NOT NULL, enum and input-length constraints. Enforce the approved source/externalReference uniqueness scope with a partial unique index when reference is present. Map optimistic locking using a version column; explain why it protects concurrent updates but does not replace intake idempotency. Document classification provenance if additional columns are approved. Evidence records belong to the correct incident; no data retrieval by following an untrusted resource reference.

Implement repository ports and adapters / mappers under incident infrastructure as agreed. Avoid returning JPA entities directly from controllers, eager loading large graphs, unbounded results and accidental cascades. Use explicit transaction boundaries for writes; consider N+1 behavior for list/read endpoints. Do not create assessment, approval or execution tables yet.

Use real PostgreSQL Testcontainers integration tests for schema migrations, domain round-trip, evidence relationships, enum mapping, uniqueness, optimistic locking, and query behavior. Test migrations on a fresh container; do not silently replace PostgreSQL with H2. Explain schema ownership: Flyway creates/changes it and Hibernate validates it. Run tests and show the migration SQL and mapping trade-offs. Never edit a migration already applied to a shared environment; use a new migration for later changes. Stop.
```

**Acceptance:** Migrations reproducible; JPA mapping validates; repository tests exercise PostgreSQL constraints.

## Prompt 5 — US-006: Durable intake, idempotency and initial event (before public API)

```text
Implement the transactional application service for incident intake. Read v0.2 Sections 5.1, 6.6, 7.1/7.3/7.6 and 8.1. Propose the transaction boundary, data model changes, repository contracts and idempotency concurrency design first; wait for approval.

For Sprint 1, accepting an incident must atomically persist the incident in OPEN, evidence references, request idempotency record and one incident.received outbox row. Add a new Flyway migration for the intake idempotency record and outbox_event; use the design's outbox columns/index. No Kafka network call in the DB transaction. No outbox publisher, Kafka listener or AI call yet. Kafka publication begins in Sprint 2. Do not claim a completed triage or published event.

Implement a stable intake idempotency key (scope per approved caller/source boundary), canonical request fingerprint excluding generated IDs and timestamps, and unique DB constraint for the key. Same key and semantically same body returns the original incident ID and accepted result; same key with materially different body -> conflict. External-reference duplication must follow the separately agreed policy. Require the key for POST if approved in Prompt 0. Explain canonicalization, retention, and behavior with simultaneous requests; use a DB-backed race-safe algorithm, not check-then-insert or an in-memory map. A database constraint violation must not be handled by continuing in an aborted transaction; use conflict-safe SQL or a fresh transaction with explicit retry/read as appropriate.

Generate stable eventId, correct eventType incident.received, eventVersion 1, occurredAt, producer, aggregateType/aggregateId, correlationId, causationId null, and payload with incidentId, source, environment, optional service/application, detectedAt and evidence IDs. Store only identifiers/minimal metadata, not logs or sensitive description. Add a resource/schema file for incident.received.v1 modeled on Section 7.6, using the agreed JSON Schema dialect/validator and enabling format validation. Validate before durable insert and check cross-field invariants in application code. Do not invent schemas for other events in Sprint 1.

Tests: success yields exactly one incident and outbox row; repeat same request yields same ID and exactly one event; changed body conflict; concurrent duplicate submissions; transaction rolls back all rows on forced failure; valid sample event passes schema; invalid version, missing required field and malformed UUID fail. Assert no events delivered yet. Provide code walkthrough, actual test results and remaining concerns. Stop.
```

**Acceptance:** Durable, atomic acceptance and working idempotency under concurrency. A crash after database commit leaves the work item available for Sprint 2 publication.

## Prompt 6 — US-005: REST API and validation

```text
Implement only Sprint 1 REST endpoints using the existing incident application service. Read Section 8.1 and propose API DTOs, validation, error responses, security boundary and pagination contract; await approval before edits.

Endpoints:
POST /api/v1/incidents -> 202 Accepted, Location header pointing to GET resource, response incidentId, OPEN status and message indicating accepted for asynchronous triage (not processed; publisher starts in Sprint 2).
GET /api/v1/incidents/{incidentId} -> 200 or 404.
GET /api/v1/incidents -> paginated 200 with approved filters (propose status, source, environment and time range) and deterministic sorting. Enforce a maximum page size and documented defaults.

Use distinct DTOs, bean validation, explicit mapping and a centralized Problem Details error response for malformed JSON, validation failures, 404, conflicting idempotency keys and duplicate external references when appropriate. Do not leak stack traces, SQL or secrets. Support optional evidence metadata from the approved example. Reject invalid enum values; caller cannot set internal status or identifiers. Propagate correlation ID (validate or generate under the agreed policy). Return the original accepted response for idempotent replay; GET returns current persisted state. Never create duplicate work items on replay.

Protect according to the previously approved local-only profile/security rules. Actuator should expose only agreed safe endpoints. Do not expose transition, reanalysis, assessment, recommendation or approval endpoints yet. No frontend.

Write controller/slice and full integration tests for success/Location, GET, pagination and filter validation, missing/invalid data, invalid UUID, unknown incident, idempotency conflict and safe errors. Supply PowerShell Invoke-RestMethod/Invoke-WebRequest examples or curl.exe examples with correct quoting, including repeat submission and conflict. Explain DTO and error design. Run tests and report actual output. Stop.
```

**Acceptance:** Three documented endpoints; valid 202 means database and outbox transaction committed; bounded list; predictable validation and error responses.

## Prompt 7 — US-007: Sprint verification and documentation

```text
Act as a senior reviewer; no new features. Read technical design v0.2 and inspect all Sprint 1 code and tests. First report findings and propose minimal fixes for my approval. Compare implementation to the accepted incident definition, exact lifecycle, PostgreSQL schema, intake event JSON Schema, REST contract and safety boundaries.

Run the complete Gradle build, unit tests, real PostgreSQL Testcontainers tests, API tests, duplicate/concurrent request tests, and a local smoke scenario against Docker Compose where available. Report commands, exact pass/fail counts, skipped tests and blockers; do not claim a test ran if it did not. Demonstrate with synthetic incident data: POST -> 202 and Location; GET -> OPEN; same key/body -> same incident ID; different body/key conflict as appropriate; list filter; exactly one outbox row with unpublished status. No Bedrock calls and no Kafka delivery yet.

Review transaction integrity, SQL constraints, optimistic locking, migration ordering, pagination, error sanitization, secret handling, local profile binding, health endpoint exposure, and log correlation. Check no unapproved dependencies, unused scaffolding or unrelated code changes. Report any gaps rather than hiding them.

Update README with Windows and Unix commands, prerequisites, Docker Compose startup/stop, profile/config variables, how to run tests, sample requests, known limitations, and data retention caution. Add concise ADRs only for decisions we approved, including rationale and alternatives. Document Sprint 2 handoff: implement outbox publisher, Kafka delivery, schema validation on consume, consumer deduplication, retries/DLT and orchestrator. No commits or pushes until I approve. Deliver a sprint review checklist and recommended next steps.
```

## Definition of done

- [ ] Approved dependencies and Java 21 wrapper build.
- [ ] PostgreSQL local container; Kafka prepared independently.
- [ ] Incident and evidence domain model and exact transition rules.
- [ ] Flyway migrations and PostgreSQL-backed persistence.
- [ ] POST /api/v1/incidents, GET by ID and paginated GET list.
- [ ] Atomic incident/evidence/idempotency/outbox transaction; concurrency verified.
- [ ] Initial event JSON Schema validated with tests.
- [ ] Unit, database and API tests pass; unrun checks disclosed.
- [ ] Synthetic smoke scenario verified; no real data or AWS access.
- [ ] README and approved ADRs; no hidden changes to technical design.

## Stop after each prompt

Review the proposed plan, ask questions, approve only that task, inspect the diff and run tests locally. Use a small commit for each completed story when you choose. The first handoff back to ChatGPT should include the initial technical decisions and the IDE agent's proposed file tree. Do not paste credentials, proprietary code or real production logs.

