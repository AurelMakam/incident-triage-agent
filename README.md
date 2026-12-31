# Incident Triage Agent

A Java 17 / Spring Boot modular monolith for the AI-powered incident triage design. Development and tests must use synthetic incident data only; do not commit credentials or production data.

## Prerequisites

- JDK 17
- Docker with a running Linux-container engine for the PostgreSQL integration test
- Git (a system Gradle installation is not required)

## Build and test

Windows PowerShell:

```powershell
.\gradlew.bat clean test
```

macOS/Linux:

```sh
./gradlew clean test
```

The bootstrap test does not need a database. `PostgresContextSmokeTest` uses Testcontainers with PostgreSQL 18.7; it is skipped when Docker is unavailable. No in-memory database is used as a substitute.

## Local development

Local configuration is enabled only with the `local` Spring profile. It binds the unauthenticated application to `127.0.0.1`, uses Flyway for schema changes, and configures Hibernate with `ddl-auto=validate`; Hibernate will not create or update tables. V1 creates incident/evidence persistence and V2 creates intake idempotency/outbox persistence.

Copy `.env.example` to `.env` before starting Compose. These are synthetic local-only values, not credentials for any shared or deployed environment. Compose reads `.env` for container interpolation; it does not automatically export those variables to a Spring Boot process run directly on the host. The `application-local.properties` fallbacks match the example for convenient local use. Never put real credentials in committed files.

Start PostgreSQL only (default; Kafka is not needed by the application yet):

```powershell
Copy-Item .env.example .env
docker compose up -d postgres
docker compose ps
```

```sh
cp .env.example .env
docker compose up -d postgres
docker compose ps
```

To start PostgreSQL and the optional single-node Kafka KRaft broker:

```sh
docker compose --profile kafka up -d postgres kafka
```

PostgreSQL is available to the host at `127.0.0.1:5432`. Kafka is optional until Sprint 2: host clients use `localhost:9092`; other Compose containers use `kafka:19092`. The controller listener is internal. This single Kafka broker is for development and testing only, not production. Both services use named volumes, so their data persists across container recreation. Health checks report when each service can accept connections.

Run the application against local PostgreSQL:

```powershell
$env:SPRING_PROFILES_ACTIVE = 'local'
.\gradlew.bat bootRun
```

```sh
SPRING_PROFILES_ACTIVE=local ./gradlew bootRun
```

Stop containers without deleting persistent data:

```sh
docker compose --profile kafka down
```

Do not add `--volumes` / `-v` unless you explicitly intend to delete the named database and Kafka data. Local containers consume machine CPU, memory, and disk while running; they do not provision AWS resources or incur AWS service charges. Kafka consumes extra resources and should remain stopped when not needed.

For any future deployed profile, define authentication, secret delivery, and restricted management endpoints explicitly. The local profile is not suitable for deployment.

## Sprint 1 REST API examples

The API remains unauthenticated in the loopback-only local profile. It accepts only synthetic incident data and requires `Idempotency-Key` for POST requests.

PowerShell, submit once:

```powershell
$body = @{
  title = "Synthetic payment latency"
  source = "SIMULATOR"
  environment = "QA"
  evidence = @(
    @{
      type = "METRICS"
      sourceSystem = "synthetic-monitor"
      resourceReference = "metric-api-1"
    }
  )
} | ConvertTo-Json -Depth 5

Invoke-RestMethod -Method Post -Uri "http://127.0.0.1:8080/api/v1/incidents" `
  -Headers @{ "Idempotency-Key" = "api-intake-1"; "X-Correlation-ID" = "corr-api-1" } `
  -ContentType "application/json" -Body $body
```

PowerShell, repeat the same request:

```powershell
Invoke-RestMethod -Method Post -Uri "http://127.0.0.1:8080/api/v1/incidents" `
  -Headers @{ "Idempotency-Key" = "api-intake-1"; "X-Correlation-ID" = "corr-api-1" } `
  -ContentType "application/json" -Body $body
```

PowerShell, changed body conflict:

```powershell
$changedBody = '{"title":"Changed synthetic title","source":"SIMULATOR","environment":"QA"}'
Invoke-RestMethod -Method Post -Uri "http://127.0.0.1:8080/api/v1/incidents" `
  -Headers @{ "Idempotency-Key" = "api-intake-1" } `
  -ContentType "application/json" -Body $changedBody
```

PowerShell, retrieve and list:

```powershell
Invoke-RestMethod -Method Get -Uri "http://127.0.0.1:8080/api/v1/incidents/<incident-id>"
Invoke-RestMethod -Method Get -Uri "http://127.0.0.1:8080/api/v1/incidents?status=OPEN&source=SIMULATOR&environment=QA&page=0&size=20"
```

curl.exe equivalents:

```powershell
curl.exe -X POST "http://127.0.0.1:8080/api/v1/incidents" `
  -H "Idempotency-Key: api-intake-1" `
  -H "X-Correlation-ID: corr-api-1" `
  -H "Content-Type: application/json" `
  -d '{"title":"Synthetic payment latency","source":"SIMULATOR","environment":"QA","evidence":[{"type":"METRICS","sourceSystem":"synthetic-monitor","resourceReference":"metric-api-1"}]}'

curl.exe "http://127.0.0.1:8080/api/v1/incidents?status=OPEN&source=SIMULATOR&environment=QA&page=0&size=20"
```

Pagination defaults to page `0` and size `20`; maximum size is `100`. The deterministic sort is `createdAt DESC, id ASC`. The API exposes no triage, reanalysis, assessment, recommendation, approval, or transition endpoints in Sprint 1.

## Sprint 1 data caution

The local database is synthetic-development state, but its named volume persists between container runs. Keep no real incident evidence or secrets in it. Use `docker compose down` to stop containers without deleting data. Use `docker compose down --volumes` only with explicit approval to delete the PostgreSQL and Kafka volumes.

## Approved ADR summary

- **PostgreSQL is the source of truth:** it preserves incidents, evidence, idempotency, audit-capable state, and unpublished work items; Kafka is transport, not the system of record.
- **Java 17, Boot 4.2.1, and Spring AI compatibility:** Java 17 remains supported, while Spring AI 2.1.x is reserved for the later model integration.
- **Separate domain and JPA models:** domain lifecycle invariants remain independent of persistence annotations; the adapter and mappers add mapping cost but protect domain boundaries.
- **Transactional outbox:** Sprint 1 atomically writes the incident, evidence, idempotency record, and unpublished `incident.received` event. Publishing was intentionally deferred to Sprint 2.
- **Local-only infrastructure:** loopback binding and no authentication are accepted only for local development. Deployable environments require authentication, authorization, secret delivery, and restricted management endpoints.

Alternatives considered include one JPA-annotated domain model, direct Kafka publication, and an in-memory idempotency map. These were rejected or deferred because they weaken domain separation, cross-system durability, or concurrent replay correctness.

## Sprint 2 handoff

Sprint 2 must implement the transactional outbox publisher, Kafka delivery, envelope validation on consume, event-ID deduplication, bounded retries, dead-letter handling, replay controls, and the triage orchestrator. Existing outbox rows must remain unpublished until the publisher is added. Kafka delivery and Bedrock calls must not occur in Sprint 1 REST or domain tests.
