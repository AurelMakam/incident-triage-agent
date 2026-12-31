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

Local configuration is enabled only with the `local` Spring profile. It binds the unauthenticated application to `127.0.0.1`, uses Flyway for schema changes, and configures Hibernate with `ddl-auto=validate`; Hibernate will not create or update tables. No migration currently exists, so database schema checks await the initial persistence migration.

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
