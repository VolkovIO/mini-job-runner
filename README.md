# MiniJobRunner

A Java learning project about persistent background jobs, concurrency, and the engineering decisions behind a job runner.

Each stage introduces a concrete problem, a small implementation, focused tests, and explicit limitations. The project is intended for learning rather than production deployment.

## Versions

| Version | Scope | Documentation |
| --- | --- | --- |
| v0.1.0 | In-memory execution with one worker, `ExecutorService`, immutable snapshots, and concurrency tests | [English](docs/v0.1.0/README.md) · [Русский](docs/v0.1.0/README.ru.md) |
| v0.2.0 | Spring Boot REST API, PostgreSQL queue, three job types, and scheduled sequential execution | [English](docs/v0.2.0/README.md) · [Русский](docs/v0.2.0/README.ru.md) |
| v0.3.0 | Four platform worker threads, direct handoff, rejection handling, concurrent claiming, and graceful shutdown | [English](docs/v0.3.0/README.md) · [Русский](docs/v0.3.0/README.ru.md) |

Version documents describe their corresponding stage. To reproduce a published version, check out its Git tag.

## Current architecture: v0.3.0

```mermaid
flowchart TD
    HTTP[HTTP client / Swagger UI] --> API[JobController / JobService]
    API --> REPO[JobRepository / JdbcTemplate]
    REPO <--> DB[(PostgreSQL jobs)]
    SCH[Spring Scheduler] --> POLL[JobPoller]
    POLL --> POOL[ThreadPoolExecutor]
    POOL --> WORKER[JobWorker]
    WORKER --> REPO
    WORKER --> HANDLER[Job handlers]
```

The API persists a job and returns its UUID. The scheduler submits commands to a pool of at most four worker threads. A worker then selects and conditionally claims a pending row, invokes its handler, and stores the result or error.

PostgreSQL is the source of truth. `SynchronousQueue` provides direct handoff without an in-memory buffer of pending commands. Rejection stops submissions for that polling invocation; subsequent invocations can try again. A rejected command has not claimed a particular database job.

Supported demonstration jobs:

- `REPORT`: simulated report generation.
- `SEND_EMAIL`: simulated delivery, with no actual email sent.
- `CALL_TASK`: a `Callable<String>` reconstructed for `UPPERCASE` or `REVERSE`; no arbitrary Java code is accepted.

## Quick start

Requirements: JDK 25, local PostgreSQL, and the included Gradle Wrapper. The project uses Spring Boot 4, JdbcTemplate, Jackson 3, Lombok, SLF4J, and springdoc. Docker, Testcontainers, Flyway, and Liquibase are not required.

Create `mini_job_runner` and `mini_job_runner_test` if they do not exist. Apply [schema.sql](src/main/resources/db/schema.sql) once in **each empty database**. Existing v0.2.0 databases use the same schema; no schema change is required for v0.3.0. Automatic schema initialization is disabled.

Set `DB_USERNAME` and `DB_PASSWORD` for your local PostgreSQL account. Commands below run from the repository root.

Windows PowerShell:

```powershell
.\gradlew.bat bootRun
```

Linux / macOS:

```bash
./gradlew bootRun
```

Open [Swagger UI](http://localhost:8080/swagger-ui/index.html) to create jobs and query their states. See the [English](docs/v0.3.0/README.md) or [Russian](docs/v0.3.0/README.ru.md) version guide for setup, API examples, concurrency, and shutdown behavior.

## Build and tests

Prepare the separate local `mini_job_runner_test` database before running the complete suite.

Windows PowerShell:

```powershell
.\gradlew.bat clean test bootJar
```

Linux / macOS:

```bash
./gradlew clean test bootJar
```

The test report is `build/reports/tests/test/index.html`. With `version = '0.3.0'` in `build.gradle`, run the packaged application using:

```bash
java -jar build/libs/mini-job-runner-0.3.0.jar
```

## Learning milestones

- v0.1.0: executors, immutable state snapshots, and coordination between threads.
- v0.2.0: Spring Boot, REST, JSON payloads, PostgreSQL, JDBC, polling, and transaction boundaries.
- v0.3.0: thread pools, admission limits, backpressure, claim races, interruption, and worker shutdown.
- Possible later work: more efficient claiming, retries, crash recovery, idempotency, and observability.

The v0.3.0 implementation uses platform threads. No virtual-thread exercise or implementation is included in this release.

## Limitations

Four workers set an upper bound on concurrent execution; they do not guarantee four busy handlers. Separate selection and claim operations can make several workers compete for the same row. The API does not limit the number of pending rows, and strict FIFO execution is not guaranteed.

Shutdown first allows running work to finish, then requests interruption if the configured grace period expires. Interruption is cooperative. A process crash, unavailable database, or unsuccessful outcome write can still leave a job in `RUNNING`.

There is no automatic retry, recovery of abandoned jobs, lease, heartbeat, or complete distributed-worker protocol. Conditional SQL does not guarantee exactly-once external side effects. The application has no authentication and is intended for local use with demonstration data.
