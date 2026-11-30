# MiniJobRunner v0.2.0

**A persistent background job queue with Spring Boot, PostgreSQL and a single scheduled worker.**

English | [Русский](README.ru.md) | [Project overview](../../README.md) | [v0.1.0](../v0.1.0/README.md)

This stage replaces the in-memory queue as the main application implementation with a PostgreSQL-backed queue. Its purpose is to learn persistent job descriptions, transaction boundaries, background processing, failure scenarios and API integration tests. It deliberately avoids unnecessary framework complexity.

## 1. Scope

- Submit a job via HTTP and receive its UUID without waiting for the handler to finish.
- Persist job type, JSON payload, status, result, error and creation time.
- Read a job's current outcome by UUID, including after an application restart.
- Process one pending job at a time through Spring Scheduler.
- Support `REPORT`, `SEND_EMAIL` and `CALL_TASK` demonstration jobs.
- Protect the `PENDING -> RUNNING` transition with a conditional SQL update.
- Provide Swagger UI and OpenAPI documentation.
- Test Java behavior and the HTTP contract using JUnit, MockMvc and Awaitility.

This document is specific to the v0.2.0 stage; it does not promise features of future releases.

## 2. Technology stack

| Component | Version / implementation |
| --- | --- |
| Java | 25 (Gradle toolchain) |
| Gradle Wrapper | 9.3.0, Groovy DSL |
| Spring Boot | 4.0.9 |
| HTTP | Spring MVC, embedded Tomcat |
| JSON | Jackson 3 (`tools.jackson.*`) |
| OpenAPI | springdoc-openapi-starter-webmvc-ui 3.0.3 |
| Persistence | PostgreSQL, pgJDBC, Spring JDBC, `JdbcTemplate`, HikariCP |
| Scheduling | Spring `@EnableScheduling` / `@Scheduled` |
| Lombok | 1.18.48 |
| Logging | SLF4J / Logback |
| Tests | JUnit Jupiter, MockMvc, JsonPath, Awaitility |

The Spring Boot BOM manages the versions of supported dependencies. No Hibernate, Spring Data JPA, Flyway, Liquibase, Docker or Testcontainers are required. The database schema is applied manually.

## 3. Local setup

Run commands from the repository root. Install JDK 25 and make sure Gradle uses it. PostgreSQL must be running locally (the development environment uses PostgreSQL 17).

Create two databases from an administrative connection, for example to the `postgres` database. Run these statements separately, outside an explicit transaction, only if the databases do not exist:

```sql
CREATE DATABASE mini_job_runner;
CREATE DATABASE mini_job_runner_test;
```

Connect separately to each database and execute [`schema.sql`](../../src/main/resources/db/schema.sql) once in each empty schema. For example, with `psql` in PATH:

```bash
psql -h localhost -p 5432 -U postgres -d mini_job_runner -v ON_ERROR_STOP=1 -f src/main/resources/db/schema.sql
psql -h localhost -p 5432 -U postgres -d mini_job_runner_test -v ON_ERROR_STOP=1 -f src/main/resources/db/schema.sql
```

Use your actual database account instead of `postgres` if needed. The account must have the necessary database and table permissions. The same script can be run in a graphical SQL client. It is not a migration or a repeatable initialization script. Do not rerun it on a populated schema without reviewing the existing objects.

Check the selected database and table:

```sql
SELECT current_database();
SELECT * FROM jobs;
```

### Configuration

`src/main/resources/application.yml`:

| Setting | Default | Purpose |
| --- | --- | --- |
| `spring.datasource.url` | `jdbc:postgresql://localhost:5432/mini_job_runner` | Main database |
| `spring.datasource.username` | `${DB_USERNAME:postgres}` | Local DB account |
| `spring.datasource.password` | `${DB_PASSWORD:postgres}` | Local DB password |
| `spring.sql.init.mode` | `never` | Disable automatic SQL initialization |
| `mini-job-runner.poll-interval-ms` | `1000` | Delay after a polling invocation finishes |
| `mini-job-runner.demo.repository-enabled` | `false` | Enable the optional repository demo |
| `logging.level.com.example.minijobrunner` | `DEBUG` | Application diagnostics |

Set real credentials through environment variables rather than committing them. The default `postgres` password is a local learning convenience, not a production recommendation.

### Windows PowerShell

```powershell
java -version
.\gradlew.bat --version
$env:DB_USERNAME = "postgres"
$env:DB_PASSWORD = "your_local_password"
.\gradlew.bat bootRun
```

### Linux / macOS

```bash
java -version
./gradlew --version
export DB_USERNAME=postgres
export DB_PASSWORD='your_local_password'
./gradlew bootRun
```

If necessary, grant the wrapper execution permission with `chmod +x gradlew` on Unix-like systems.

Swagger UI: <http://localhost:8080/swagger-ui/index.html>  
OpenAPI JSON: <http://localhost:8080/v3/api-docs>  
OpenAPI YAML: <http://localhost:8080/v3/api-docs.yaml>

`bootRun` runs the Spring Boot application. Use `bootJar` to build its executable JAR. The old v0.1.0 `run` command is no longer the main application's entry point.

## 4. Architecture and responsibilities

```mermaid
flowchart TD
    C[Client / Swagger UI] --> A[JobController]
    A --> S[JobService]
    S --> R[JobRepository / JdbcTemplate]
    R <--> D[(PostgreSQL jobs)]
    SCH[Spring Scheduler] --> P[JobPoller]
    P --> R
    P --> H[Job handlers]
    H -. result or exception .-> P
```

The HTTP request and the scheduled worker execute independently. There is no in-memory executor queue in the persistent execution path; PostgreSQL holds the pending work. The scheduler calls handlers synchronously in its own background thread. With the default platform-thread scheduler configuration, this means sequential execution.

| Component / package | Responsibility |
| --- | --- |
| `MiniJobRunnerApplication` | Starts Boot and enables scheduling |
| `api` | `JobController`, `CreateJobRequest`, `JobCreatedResponse`, OpenAPI examples |
| `service.JobService` | Validate the typed payload, serialize it, create a UUID, persist it and read snapshots |
| `core` | `Job`, `JobSnapshot`, `JobType`, `JobStatus` and domain-specific exceptions |
| `repository.JobRepository` | Explicit SQL, `RowMapper`, conditional state transitions |
| `worker.JobPoller` | Find, claim, deserialize and execute jobs; persist outcomes |
| Job handlers and request records | `ReportJobHandler`, `EmailJobHandler`, `CallableTaskHandler` and their typed request records |
| `config.AppConfiguration` | Registers handler beans while keeping handlers independent of Spring APIs |
| `demo` | Optional repository demonstration and the old `demo.inmemory` runner |

In the release layout, the three handler/request pairs live together in a single `handler` package. This avoids separate packages for each small demonstration. The v0.1.0 `Main` and `MiniJobRunner` are retained in `demo.inmemory` for Java concurrency exercises; they are not used by the persistent REST application.

## 5. REST API

| Method | Path | Success | Client errors |
| --- | --- | --- | --- |
| POST | `/jobs` | `202 Accepted` + `jobId` | `400 Bad Request` for invalid request/type/payload |
| GET | `/jobs/{id}` | `200 OK` + snapshot | `400` for malformed UUID, `404` for unknown UUID |

The request body for POST has a `type` and a JSON object `payload`. Use `Content-Type: application/json`.

### REPORT

```json
{
  "type": "REPORT",
  "payload": { "name": "sales" }
}
```

`name` must not be null or blank. The handler simulates five seconds of report generation and returns `Report generated: sales`. The delay makes `RUNNING` observable during debugging; it is not a scheduler setting.

### SEND_EMAIL

```json
{
  "type": "SEND_EMAIL",
  "payload": {
    "to": "user@example.com",
    "subject": "Report",
    "body": "Report is ready"
  }
}
```

All three fields must be non-blank. No email address format check or real SMTP delivery is implemented. The handler logs the simulated message and returns `Email simulated for user@example.com`. Use fictitious data: addresses, subjects and bodies are logged.

### CALL_TASK

```json
{
  "type": "CALL_TASK",
  "payload": {
    "operation": "UPPERCASE",
    "text": "hello world"
  }
}
```

The supported operations are `UPPERCASE` and `REVERSE`. Both `operation` and `text` must be non-null; empty text is allowed. `UPPERCASE` uses `Locale.ROOT` and returns `HELLO WORLD` for the example. `REVERSE` reverses the input string.

This job stores a descriptor, not serialized Java bytecode or a Java lambda. The handler reconstructs a `Callable<String>` for an allowlisted operation and calls it synchronously. Asynchronous execution comes from the scheduler, not from `Callable.call()`. Unlike JobRunr's method-call analysis, no ASM, arbitrary method invocation, class names or reflection supplied by clients are involved.

### Responses

Example response to POST (UUIDs vary):

```http
HTTP/1.1 202 Accepted
Content-Type: application/json
```

```json
{"jobId":"ec07d352-7726-4815-bd31-92f11b091baf"}
```

Request `GET /jobs/ec07d352-7726-4815-bd31-92f11b091baf` to read the latest state. An example completed report:

```json
{
  "id": "ec07d352-7726-4815-bd31-92f11b091baf",
  "status": "SUCCEEDED",
  "result": "Report generated: sales",
  "error": null
}
```

`202` means the job was accepted and stored, not that it finished successfully. A fast job may complete before the client receives or reads the response. GET returns `200` for all existing job states, including `FAILED`: the lookup succeeded even when the background operation did not.

Examples of invalid POSTs: missing payload, unknown job type, blank report name, email payload without required fields, unsupported callable operation. Type and payload errors at submission are request errors, not persisted `FAILED` jobs. Unexpected serialization or database failures are not converted into validation errors; the application does not return a successful `202` in that case.

## 6. Data model and JSON

The SQL schema has a single `jobs` table:

| Column | Type | Meaning |
| --- | --- | --- |
| `id` | `UUID PRIMARY KEY` | Generated in Java at submission |
| `type` | `VARCHAR(50) NOT NULL` | Job type name |
| `payload` | `JSONB NOT NULL` | Serialized, typed input data |
| `status` | `VARCHAR(20) NOT NULL DEFAULT 'PENDING'` | Current lifecycle state |
| `result` | `TEXT` | Returned string after success |
| `error` | `TEXT` | Exception description on failure |
| `created_at` | `TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP` | Database-assigned creation instant |

`chk_jobs_status` restricts status to the four supported states. Job types are not constrained by a database `CHECK`, so adding a type does not require changing the schema. The REST API still accepts only known enum values. To avoid a poison job blocking the queue, `RowMapper` reads stored type strings without enum conversion; `JobType.valueOf()` is called inside the worker's exception-handling block. This lets unknown stored types become `FAILED` in the single-version application rather than repeatedly failing before claim. Different worker versions would require a more careful compatibility strategy.

```sql
CREATE INDEX idx_jobs_pending
    ON jobs (created_at, id)
    WHERE status = 'PENDING';
```

The partial index supports the worker's oldest-first lookup without indexing every completed job. PostgreSQL can choose a sequential scan for a small table. `created_at, id` gives deterministic ordering among visible candidates, but does not promise strict FIFO under concurrent submissions.

`CreateJobRequest` accepts `JobType` and `JsonNode`. The service converts the tree to the appropriate typed record with Jackson 3 `treeToValue()`, letting the record constructor enforce its rules, then serializes that record to a string. `CAST(? AS jsonb)` converts the JDBC string parameter to PostgreSQL JSONB. The worker deserializes that stored JSON into the matching record with `readValue()` before calling the handler.

`Job` represents the full stored row. `JobSnapshot.from(Job)` is a static factory that exposes only ID, status, result and error. The public status response is not a copy of the complete database row. A previously read immutable record does not update when another SQL statement changes the database.

### Date and time

`created_at` represents a moment, not a local calendar time. PostgreSQL `TIMESTAMPTZ` does not preserve the original zone name or original offset. In Java the model uses `Instant`. The JDBC driver reads `TIMESTAMPTZ` as `OffsetDateTime`; the mapper converts it:

```java
rs.getObject("created_at", OffsetDateTime.class).toInstant()
```

Different timezone displays can represent the same instant. PostgreSQL's timestamp precision is not the full nanosecond precision of Java `Instant`.

## 7. Lifecycle and SQL claiming

```mermaid
stateDiagram-v2
    [*] --> PENDING
    PENDING --> RUNNING: conditional UPDATE
    RUNNING --> SUCCEEDED: normal return
    RUNNING --> FAILED: handled exception
```

| State | Meaning | Result | Error |
| --- | --- | --- | --- |
| `PENDING` | Stored and waiting to be claimed | null | null |
| `RUNNING` | Claimed; handler may not yet have started | null | null |
| `SUCCEEDED` | Handler returned and outcome was stored | returned string | null |
| `FAILED` | Execution/deserialization error was caught and saved | null | exception description |

The poller uses `@Scheduled(fixedDelayString = "${mini-job-runner.poll-interval-ms:1000}")`. A delay is measured from the end of one invocation to the next start. It processes at most one job per invocation; the default single scheduler thread does not run this poller in parallel with itself.

First, find the next candidate:

```sql
SELECT id, type, payload, status, result, error, created_at
FROM jobs
WHERE status = 'PENDING'
ORDER BY created_at, id
LIMIT 1;
```

Then attempt to claim it:

```sql
UPDATE jobs SET status = 'RUNNING'
WHERE id = ? AND status = 'PENDING';
```

`JdbcTemplate.update()` returns the affected row count. The handler runs only if one row changed. At PostgreSQL's default `READ COMMITTED` isolation, competing attempts to change the same `PENDING` row cannot both win this transition while no reset to `PENDING` is allowed. Selection and claim are separate operations: another worker may win between them. The implementation is not a complete distributed worker protocol and does not use `SKIP LOCKED`.

The final updates require `status = 'RUNNING'` and validate that one row was changed. A successful update sets `SUCCEEDED`, saves the result and clears the error; a failed update sets `FAILED`, clears the result and stores the exception description. Invalid transitions are reported with the job UUID.

## 8. Transaction boundaries and failure handling

```mermaid
sequenceDiagram
    participant C as Client
    participant A as JobController / JobService
    participant D as PostgreSQL
    participant P as JobPoller
    participant H as Handler
    C->>A: POST /jobs
    A->>D: INSERT PENDING (commit)
    A-->>C: 202 + jobId
    P->>D: SELECT next PENDING
    P->>D: UPDATE RUNNING (commit)
    D-->>P: 1 affected row
    P->>H: Deserialize and execute
    H-->>P: Result or exception
    P->>D: UPDATE final state (commit)
    C->>A: GET /jobs/{id}
    A->>D: SELECT by ID
    A-->>C: 200 + snapshot
```

The timeline illustrates one possible order, not a guarantee that the worker waits for the HTTP response. With the default JDBC auto-commit configuration and no surrounding transaction, each SQL operation has its own short transaction. Do not put one `@Transactional` around the entire `poll()` or handler execution: long-running work should not hold a database connection and a claim transaction open.

The `try/catch` covers job deserialization and handler execution. The successful outcome write is intentionally outside that catch. A storage failure after successful handler execution is different from a handler failure; it must not be incorrectly classified as `FAILED`. A failed outcome write or a process crash can leave `RUNNING` in the database. Recovery is deliberately not implemented.

## 9. Testing

The main integration tests use `@SpringBootTest`, `@AutoConfigureMockMvc` and `@ActiveProfiles("test")`. The test profile in `src/test/resources/application-test.yml` points to `mini_job_runner_test`; it inherits other configuration unless overridden. The same SQL schema must already exist in that database.

Run the complete suite:

```powershell
.\gradlew.bat test --rerun-tasks
```

```bash
./gradlew test --rerun-tasks
```

HTML report: `build/reports/tests/test/index.html`. To run only the old in-memory tests, which do not need PostgreSQL, use `test --tests '*MiniJobRunnerTest'` with the appropriate wrapper command.

| Tests | Purpose |
| --- | --- |
| `MiniJobRunnerTest` | In-memory outcomes, independent IDs, intermediate states, shutdown and unknown IDs; `CountDownLatch` controls ordering |
| `ReportJobRequestTest` | Regular and parameterized validation tests intentionally coexist for educational comparison |
| `JobControllerTest` | POST/GET integration, expected results, HTTP 400 and HTTP 404 |

MockMvc runs the real MVC dispatch pipeline without opening a network port. PostgreSQL, the repository, scheduler and handlers are real. `Awaitility.untilAsserted()` waits for the externally observable successful state, instead of assuming the job has completed immediately. The integration test uses `@MethodSource` to check all three job types.

Do not mark the asynchronous integration test `@Transactional`: the worker operates in a different thread and cannot see the uncommitted insert. Use explicit cleanup after each test instead. The per-test cleanup deletes the test's own UUID only when the row is not `RUNNING`; a running job may remain after a timeout, and an insert whose ID was never captured may also remain. Keep the test database separate, do not run unrelated jobs in it, and inspect/clean it manually if a test fails. Older records from earlier runs are not automatically removed by per-test cleanup.

For a manual reset of the **disposable test database only**, stop all applications using it and confirm the database first:

```sql
SELECT current_database(); -- must be mini_job_runner_test
-- Execute separately only after verifying the database:
DELETE FROM jobs;
```

Never run the reset against the main database. No Testcontainers are required, so the full test suite depends on a prepared local PostgreSQL server.

## 10. Engineering experiments

These experiments can be reproduced locally using Swagger UI, SQL and a debugger. The project author reported the expected results for the success/failure, restart and interrupted-process experiments during development. The unknown-type experiment is an additional release verification.

### Normal execution and persistence

Submit each of the three job types and read its result. Restart the application and repeat GET with the same IDs. Stored records remain available. Insert a valid `PENDING` job while the application is stopped, then start the application: the worker picks it up without a new HTTP request.

### Error and continuation

With the application stopped, insert two demonstration records, assuming these reserved IDs are unused:

```sql
INSERT INTO jobs (id, type, payload, created_at)
VALUES
  ('00000000-0000-0000-0000-000000000101', 'REPORT',
   '{"name":""}', CURRENT_TIMESTAMP - INTERVAL '1 second'),
  ('00000000-0000-0000-0000-000000000102', 'REPORT',
   '{"name":"reliability-demo"}', CURRENT_TIMESTAMP);
```

On startup the invalid payload fails record construction during deserialization and becomes `FAILED`; the next report becomes `SUCCEEDED`. This bypasses HTTP validation deliberately. To verify the unknown-type defense, repeat with an unused ID and `type = 'UNKNOWN'`, followed by a valid pending job: the expected result is `FAILED` followed by `SUCCEEDED`.

### Observe RUNNING

The report handler sleeps for five seconds to make it easier to observe `RUNNING`. Alternatively, pause on `execute(job)` just after successful `markRunning()`, then inspect the database from an independent SQL session. The previously loaded Java `Job` may still contain `PENDING`, because it is an immutable snapshot read before the update.

### Crash after claim

Pause after the `RUNNING` update has committed, before invoking the handler. Confirm `RUNNING` in the database, then forcibly terminate only the application JVM (not PostgreSQL). Restart without the breakpoint. The job remains `RUNNING`, while subsequent `PENDING` jobs can still be processed.

Simply resetting every `RUNNING` job to `PENDING` is not a general recovery solution: a crashed process might have completed an external side effect before it could store `SUCCEEDED`. Retrying may duplicate that side effect. Recovery, idempotency and ownership will be studied later.

After experiments, remove only the demonstration rows by their recorded UUIDs when they are no longer in use. The simulated email does not send actual email.

## 11. Optional demonstrations

`RepositoryDemoConfiguration` registers an `ApplicationRunner` only when `mini-job-runner.demo.repository-enabled=true`:

```powershell
.\gradlew.bat bootRun --args="--mini-job-runner.demo.repository-enabled=true"
```

It inserts a new report and logs its stored representation at every enabled startup. Since polling is also active, its state can already have changed when read. Leave this option disabled during normal runs and tests. The demo does not automatically delete the inserted job.

The historical in-memory implementation can be run by choosing `demo.inmemory.Main` in an IDE. For the original v0.1.0 implementation, commands and documentation, use its Git tag.

## 12. Guarantees and deliberate limitations

The persistent implementation stores accepted jobs and outcomes, claims each pending job by a conditional update and executes jobs sequentially in the default configuration. Pending jobs survive normal application restarts as long as PostgreSQL data is retained. The implementation does not guarantee every accepted job reaches a terminal state.

- One scheduled worker, one job per poll, with an additional delay after each job. No independent execution pool or backpressure.
- No retry, cancellation, delayed scheduling, lease, heartbeat or recovery of stuck `RUNNING` jobs.
- No complete distributed claim protocol, strict global FIFO, at-least-once or exactly-once guarantee.
- No custom graceful-drain guarantee for persistent jobs during shutdown; no protection against every possible `Throwable` or infrastructure failure.
- Current state only; no history, attempt counters or execution timestamps, no automatic retention/cleanup of completed application jobs.
- No authentication, real email sending, real report generation or arbitrary callable deserialization. Logs and stored errors can contain demonstration data. Local trusted use only.
- Schema and test databases must be prepared manually; there is no migration system or containerized test infrastructure yet.

## 13. What was learned and what comes next

v0.1.0 introduced `ExecutorService`, thread-safe state, immutable snapshots, shutdown and controlled concurrency tests. v0.2.0 adds REST contracts, JSON descriptors, JDBC and `RowMapper`, time mapping, a partial index, conditional SQL claiming, short transaction boundaries, scheduler execution and observable failure scenarios.

The next planned stage, v0.3.0, focuses on bounded parallel execution: separate polling from actual execution, revisit `ExecutorService` and `ThreadPoolExecutor`, limit worker capacity, handle submission rejection and study worker shutdown. Distributed claiming, retries, recovery, idempotency and metrics remain later topics.

## References

- [Spring Boot testing](https://docs.spring.io/spring-boot/reference/testing/spring-boot-applications.html)
- [Spring MVC Test / MockMvc](https://docs.spring.io/spring-framework/reference/testing/mockmvc.html)
- [Spring task execution and scheduling](https://docs.spring.io/spring-framework/reference/integration/scheduling.html)
- [Spring JDBC](https://docs.spring.io/spring-framework/reference/data-access/jdbc/core.html)
- [PostgreSQL partial indexes](https://www.postgresql.org/docs/17/indexes-partial.html)
- [PostgreSQL transaction isolation](https://www.postgresql.org/docs/17/transaction-iso.html)
- [PostgreSQL date/time types](https://www.postgresql.org/docs/17/datatype-datetime.html)
- [pgJDBC Java time support](https://jdbc.postgresql.org/documentation/query/#using-java-8-date-and-time-classes)
- [springdoc OpenAPI](https://springdoc.org/)
