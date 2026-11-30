# MiniJobRunner

A small Java learning project that explores how persistent background job systems work, from a single in-memory executor to a database-backed queue and, in later stages, concurrent and distributed execution.

The goal is to understand engineering trade-offs, not to build a production replacement for JobRunr. Each stage introduces a concrete problem, a minimal implementation, tests, and documented limitations.

## Versions

| Version | Scope | Documentation |
| --- | --- | --- |
| v0.1.0 | In-memory execution with one worker, `ExecutorService`, immutable snapshots and concurrency tests | [English](docs/v0.1.0/README.md) · [Русский](docs/v0.1.0/README.ru.md) |
| v0.2.0 | Spring Boot REST API, PostgreSQL-backed queue, three job types, scheduled sequential execution | [English](docs/v0.2.0/README.md) · [Русский](docs/v0.2.0/README.ru.md) |
| v0.3.0 (planned) | Bounded parallel execution and worker lifecycle | — |

Version-specific documentation describes the corresponding stage. Check out its Git tag if you want to reproduce that stage rather than run the latest code.

## Current architecture (v0.2.0)

```mermaid
flowchart LR
    C[HTTP client / Swagger UI] --> A[JobController]
    A --> S[JobService]
    S --> R[JobRepository]
    R <--> DB[(PostgreSQL)]
    SCH[Spring Scheduler] --> P[JobPoller]
    P --> R
    P --> H[Job handlers]
```

The application accepts a job, persists its type and JSON payload, and returns a UUID. A scheduled worker later claims the job, executes its handler, and stores the result or error. PostgreSQL is the source of truth for the persistent implementation.

Supported demonstration jobs:

- `REPORT` — simulated report generation.
- `SEND_EMAIL` — simulated email delivery; no real messages are sent.
- `CALL_TASK` — reconstructs a `Callable<String>` for an explicitly supported operation (`UPPERCASE` or `REVERSE`). No arbitrary Java code is accepted.

## Quick start

Requirements: JDK 25, local PostgreSQL (developed for PostgreSQL 17), Gradle Wrapper 9.3.0. No Docker or Testcontainers are required.

Create `mini_job_runner` and `mini_job_runner_test` on your PostgreSQL server. Execute [`src/main/resources/db/schema.sql`](src/main/resources/db/schema.sql) once in **each** empty database. The application does not initialize its schema automatically.

Set `DB_USERNAME` and `DB_PASSWORD` for your local PostgreSQL account. The default credentials in the application configuration are for local learning only.

Windows PowerShell (from the repository root):

```powershell
.\gradlew.bat bootRun
```

Linux / macOS:

```bash
./gradlew bootRun
```

Open [Swagger UI](http://localhost:8080/swagger-ui/index.html) to submit jobs and check their outcomes. See the [v0.2.0 documentation](docs/v0.2.0/README.md) for database setup, API examples, configuration, tests and failure experiments.

The full test suite uses the separate local `mini_job_runner_test` database. Prepare its schema before running `gradlew test`.

## Learning roadmap

- v0.1.0: Java concurrency, executor lifecycle, thread-safe state.
- v0.2.0: Spring Boot, REST, JSON payloads, PostgreSQL, JDBC, polling and transaction boundaries.
- v0.3.0 (planned): worker pool, bounded capacity, parallel execution and shutdown.
- Later: distributed claiming, retries, crash recovery, idempotency and observability.

## Limitations

This is an educational project. The current persistent runner processes one job at a time, has no automatic retry or crash recovery, and may leave a job in `RUNNING` after an interrupted process or a failed outcome write. It does not claim at-least-once or exactly-once execution. There is no authentication; use it in a trusted local environment with demonstration data only.
